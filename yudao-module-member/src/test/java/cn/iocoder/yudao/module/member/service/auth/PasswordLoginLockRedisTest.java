package cn.iocoder.yudao.module.member.service.auth;

import cn.iocoder.yudao.framework.common.biz.system.oauth2.OAuth2TokenCommonApi;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.dto.OAuth2AccessTokenRespDTO;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.controller.app.auth.AppAuthController;
import cn.iocoder.yudao.module.member.controller.app.auth.vo.AppAuthLoginReqVO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import cn.iocoder.yudao.module.system.api.logger.LoginLogApi;
import cn.iocoder.yudao.module.system.controller.admin.auth.AuthController;
import cn.iocoder.yudao.module.system.controller.admin.auth.vo.AuthLoginReqVO;
import cn.iocoder.yudao.module.system.dal.dataobject.user.AdminUserDO;
import cn.iocoder.yudao.module.system.framework.captcha.core.PasswordLoginCaptcha;
import cn.iocoder.yudao.module.system.framework.password.PasswordLoginGuard;
import cn.iocoder.yudao.module.system.framework.password.PasswordLoginLockProperties;
import cn.iocoder.yudao.module.system.service.auth.AdminAuthServiceImpl;
import cn.iocoder.yudao.module.system.service.logger.LoginLogService;
import cn.iocoder.yudao.module.system.service.oauth2.OAuth2TokenService;
import cn.iocoder.yudao.module.system.service.user.AdminUserService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.spring.data.connection.RedissonConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.AUTH_LOGIN_BAD_CREDENTIALS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 显式指定一次性本地 Redis 的端口才运行；不访问外部账号、短信或支付服务。 */
@EnabledIfEnvironmentVariable(named = "VERIFY_REDIS_PORT", matches = "[0-9]+")
class PasswordLoginLockRedisTest {
    private static RedissonClient client;
    private static StringRedisTemplate redis;
    private final PasswordLoginLockProperties properties = new PasswordLoginLockProperties();
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private PasswordLoginGuard guard;

    @BeforeAll
    static void start() {
        Config config = new Config();
        config.useSingleServer().setAddress("redis://127.0.0.1:" + System.getenv("VERIFY_REDIS_PORT"));
        client = Redisson.create(config);
        redis = new StringRedisTemplate(new RedissonConnectionFactory(client));
    }

    @AfterAll
    static void stop() {
        if (client != null) {
            client.shutdown();
        }
    }

    @BeforeEach
    void init() {
        TenantContextHolder.setTenantId(ThreadLocalRandom.current().nextLong(1000000, Long.MAX_VALUE - 1));
        request.setRemoteAddr("192.0.2.1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        guard = new PasswordLoginGuard(redis, properties, true, encoder);
    }

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void actualControllersEnforceBothLocksAndNeverIssueLockedTokens() {
        var captcha = mock(PasswordLoginCaptcha.class);
        var admin = new AuthController();
        var adminAuth = new AdminAuthServiceImpl();
        var admins = mock(AdminUserService.class);
        var adminTokens = mock(OAuth2TokenService.class);
        ReflectionTestUtils.setField(admin, "authService", adminAuth);
        ReflectionTestUtils.setField(adminAuth, "passwordLoginCaptcha", captcha);
        ReflectionTestUtils.setField(adminAuth, "passwordLoginGuard", guard);
        ReflectionTestUtils.setField(adminAuth, "userService", admins);
        ReflectionTestUtils.setField(adminAuth, "loginLogService", mock(LoginLogService.class));
        ReflectionTestUtils.setField(adminAuth, "oauth2TokenService", adminTokens);
        var account = AdminUserDO.builder().id(7L).username("TestAdmin").password("hash").status(0).build();
        when(admins.getUserByUsername(anyString())).thenReturn(account);
        when(admins.isPasswordMatch("right", "hash")).thenReturn(true);
        var adminDenied = cn.iocoder.yudao.module.system.enums.ErrorCodeConstants.AUTH_LOGIN_BAD_CREDENTIALS;
        for (int i = 0; i < 5; i++) {
            String username = i % 2 == 0 ? "TestAdmin" : "testadmin";
            assertServiceException(() -> admin.login(AuthLoginReqVO.builder().username(username)
                    .password("wrong").build()), adminDenied);
        }
        request.setRemoteAddr("192.0.2.2");
        assertServiceException(() -> admin.login(AuthLoginReqVO.builder().username("testadmin")
                .password("right").build()), adminDenied);
        verify(admins, never()).isPasswordMatch("right", "hash");
        verifyNoInteractions(adminTokens);

        var member = new AppAuthController();
        var memberAuth = new MemberAuthServiceImpl();
        var members = mock(MemberUserService.class);
        when(members.withVerifiedCredentials(any(), any())).thenAnswer(inv -> inv.getArgument(1, java.util.function.Supplier.class).get());
        var memberTokens = mock(OAuth2TokenCommonApi.class);
        ReflectionTestUtils.setField(member, "authService", memberAuth);
        ReflectionTestUtils.setField(memberAuth, "passwordLoginCaptcha", captcha);
        ReflectionTestUtils.setField(memberAuth, "passwordLoginGuard", guard);
        ReflectionTestUtils.setField(memberAuth, "userService", members);
        ReflectionTestUtils.setField(memberAuth, "loginLogApi", mock(LoginLogApi.class));
        ReflectionTestUtils.setField(memberAuth, "oauth2TokenApi", memberTokens);
        String mobile = "13000000000";
        when(members.getUserByMobile(mobile)).thenReturn(MemberUserDO.builder().id(7L).mobile(mobile)
                .password("hash").status(0).build());
        when(members.isPasswordMatch("right", "hash")).thenReturn(true);
        when(memberTokens.createAccessToken(any())).thenReturn(new OAuth2AccessTokenRespDTO().setUserId(7L));
        var wrong = AppAuthLoginReqVO.builder().mobile(mobile).password("wrong").build();
        var right = AppAuthLoginReqVO.builder().mobile(mobile).password("right").build();
        for (int i = 0; i < 4; i++) {
            assertServiceException(() -> member.login(wrong), AUTH_LOGIN_BAD_CREDENTIALS);
        }
        assertEquals(7L, member.login(right).getData().getUserId());
        for (int i = 0; i < 5; i++) {
            assertServiceException(() -> member.login(wrong), AUTH_LOGIN_BAD_CREDENTIALS);
        }
        assertServiceException(() -> member.login(right), AUTH_LOGIN_BAD_CREDENTIALS);
        verify(members, times(1)).isPasswordMatch("right", "hash");
        verify(memberTokens, times(1)).createAccessToken(any());
        TenantContextHolder.setTenantId(TenantContextHolder.getRequiredTenantId() + 1);
        assertEquals(7L, member.login(right).getData().getUserId());
    }

    @Test
    void blockedAttemptsDoNotClearOrExtendLockedStateEvenWhenAlreadyInFlight() {
        String key = guard.begin(UserTypeEnum.MEMBER, 8L, "fake", AUTH_LOGIN_BAD_CREDENTIALS);
        for (int i = 0; i < 5; i++) {
            guard.fail(key, AUTH_LOGIN_BAD_CREDENTIALS);
        }
        var before = redis.opsForHash().entries(key);
        assertEquals("1", before.get("level"));
        assertEquals(Duration.ofMinutes(30).toMillis(), Long.parseLong((String) before.get("untilAt"))
                - Long.parseLong((String) before.get("last")));
        assertThrows(ServiceException.class, () -> guard.succeed(key, AUTH_LOGIN_BAD_CREDENTIALS));
        guard.fail(key, AUTH_LOGIN_BAD_CREDENTIALS);
        assertEquals(before, redis.opsForHash().entries(key));
        assertTrue(redis.getExpire(key, TimeUnit.HOURS) >= 23);
        for (long minutes : new long[]{60, 120, 120}) {
            redis.opsForHash().put(key, "untilAt", "0");
            guard.fail(key, AUTH_LOGIN_BAD_CREDENTIALS);
            guard.fail(key, AUTH_LOGIN_BAD_CREDENTIALS);
            assertEquals(key, guard.begin(UserTypeEnum.MEMBER, 8L, "alias", AUTH_LOGIN_BAD_CREDENTIALS));
            guard.fail(key, AUTH_LOGIN_BAD_CREDENTIALS);
            var state = redis.opsForHash().entries(key);
            assertEquals(Duration.ofMinutes(minutes).toMillis(), Long.parseLong((String) state.get("untilAt"))
                    - Long.parseLong((String) state.get("last")));
        }
    }

    @Test
    void onlyTrustedDirectProxyMaySupplyTheRealIp() {
        properties.setIpPerMinute(1);
        properties.setTrustedProxies(Set.of("192.0.2.9"));
        request.setRemoteAddr("192.0.2.8");
        request.addHeader("X-Real-IP", "198.51.100.1");
        guard.requireSource(AUTH_LOGIN_BAD_CREDENTIALS);
        request.removeHeader("X-Real-IP");
        request.addHeader("X-Real-IP", "198.51.100.2");
        assertThrows(ServiceException.class, () -> guard.requireSource(AUTH_LOGIN_BAD_CREDENTIALS));
        request.setRemoteAddr("192.0.2.9");
        guard.requireSource(AUTH_LOGIN_BAD_CREDENTIALS);
        request.removeHeader("X-Real-IP");
        assertThrows(ServiceException.class, () -> guard.requireSource(AUTH_LOGIN_BAD_CREDENTIALS));
    }
}
