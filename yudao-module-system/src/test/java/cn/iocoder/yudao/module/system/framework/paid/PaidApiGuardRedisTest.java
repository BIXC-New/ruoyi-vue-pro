package cn.iocoder.yudao.module.system.framework.paid;

import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaService;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.framework.password.PasswordLoginLockProperties;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard.Budget;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.spring.data.connection.RedissonConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "VERIFY_REDIS_PORT", matches = "[0-9]+")
class PaidApiGuardRedisTest {
    private static RedissonClient client;
    private static StringRedisTemplate redis;
    private final PasswordLoginLockProperties proxies = new PasswordLoginLockProperties();
    private final PaidApiProperties limits = new PaidApiProperties();
    private final PaidQuotaService quotas = org.mockito.Mockito.mock(PaidQuotaService.class);
    private final PaidApiGuard guard = new PaidApiGuard(redis, quotas, limits, proxies);

    @BeforeEach
    void quotaDefaults() {
        org.mockito.Mockito.when(quotas.tenant()).thenAnswer(call -> TenantContextHolder.getRequiredTenantId());
        org.mockito.Mockito.when(quotas.limit("sms")).thenAnswer(call -> limits.getSmsTenantDay());
    }
    @BeforeAll
    static void start() {
        Config config = new Config();
        config.useSingleServer().setDatabase(8).setAddress("redis://127.0.0.1:" + System.getenv("VERIFY_REDIS_PORT"));
        client = Redisson.create(config);
        redis = new StringRedisTemplate(new RedissonConnectionFactory(client));
    }

    @AfterAll
    static void stop() {
        if (client != null) {
            client.shutdown();
        }
    }


    @Test
    void trustedPeerOnly() {
        var req = new MockHttpServletRequest();
        req.setRemoteAddr("192.0.2.1");
        req.addHeader("X-Real-IP", "192.0.2.2");
        req.addHeader("X-Forwarded-For", "192.0.2.3");
        assertEquals("192.0.2.1", guard.source(req));
        proxies.setTrustedProxies(Set.of("192.0.2.1"));
        assertEquals("192.0.2.2", guard.source(req));
        req.removeHeader("X-Real-IP");
        assertThrows(ServiceException.class, () -> guard.source(req));
    }

    @Test
    void optionalIpDoesNotDisableActorBudget() {
        limits.setAuxiliaryIpEnabled(false);
        limits.setSmsUserHour(1);
        var req = new MockHttpServletRequest();
        var actor = new cn.iocoder.yudao.framework.security.core.LoginUser().setUserType(1).setId(42L);
        var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
        try {
            context.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                    actor, null, java.util.List.of()));
            guard.requireRequest(req, PaidApi.Resource.SMS);
            req.setRemoteAddr("192.0.2.4");
            assertThrows(ServiceException.class, () -> guard.requireRequest(req, PaidApi.Resource.SMS));
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test
    void concurrentOtpOneWinner() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            var tasks = IntStream.range(0, 16).mapToObj(i -> (Callable<Integer>) () -> {
                try {
                    guard.requireOtp("00000000000", Duration.ofMinutes(1), 10);
                    return 1;
                } catch (ServiceException denied) {
                    return 0;
                }
            }).toList();
            int accepted = 0;
            for (var result : pool.invokeAll(tasks)) accepted += result.get();
            assertEquals(1, accepted);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void tenantDenialDoesNotDebitGlobalBudget() {
        limits.setSmsTenantDay(1);
        limits.setSmsGlobalDay(2);
        try {
            TenantContextHolder.setTenantId(1L);
            guard.requireSms("00000000001");
            assertThrows(ServiceException.class, () -> guard.requireSms("00000000002"));
            TenantContextHolder.setTenantId(2L);
            guard.requireSms("00000000002");
            TenantContextHolder.setTenantId(3L);
            assertThrows(ServiceException.class, () -> guard.requireSms("00000000003"));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    void weightedCounterHasExpiryAndHonorsBoundary() {
        var type = PaidApi.Resource.TRACKING;
        guard.reserve(type, new Budget("test", 8, 60_000, 5));
        assertThrows(ServiceException.class, () -> guard.reserve(type, new Budget("test", 8, 60_000, 4)));
        guard.reserve(type, new Budget("test", 8, 60_000, 3));
        assertTrue(redis.getExpire("paid:v1:{TRACKING}:test") > 0);
    }

    @Test
    void lowerAndRaiseWithoutResetAndRejectWrongTenant() {
        TenantContextHolder.setTenantId(901L);
        try {
            org.mockito.Mockito.when(quotas.limit("tracking")).thenReturn(2, 1, 2, 2);
            guard.requireTracking(901L, "test", "one");
            assertThrows(ServiceException.class, () -> guard.requireTracking(901L, "test", "two"));
            guard.requireTracking(901L, "test", "two");
            assertThrows(ServiceException.class, () -> guard.requireTracking(901L, "test", "three"));
            assertThrows(ServiceException.class, () -> guard.requireTracking(902L, "test", "other"));
            assertEquals("2", redis.opsForValue().get("paid:v1:{TRACKING}:tenant:901"));
            for (var type : java.util.List.of(PaidApi.Resource.ADDRESS_SUGGESTION, PaidApi.Resource.LOCAL_DELIVERY)) {
                String key = type == PaidApi.Resource.LOCAL_DELIVERY ? "delivery" : "address";
                org.mockito.Mockito.when(quotas.limit(key)).thenReturn(1);
                var daily = new Budget("tenant:day:901", 100, 86_400_000);
                guard.reserve(type, daily);
                assertThrows(ServiceException.class, () -> guard.reserve(type, daily));
                assertThrows(ServiceException.class, () -> guard.reserve(type, new Budget("tenant:day:902", 100, 86_400_000)));
            }
        } finally {
            TenantContextHolder.clear();
        }
    }
}
