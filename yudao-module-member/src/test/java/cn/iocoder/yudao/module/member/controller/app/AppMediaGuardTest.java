package cn.iocoder.yudao.module.member.controller.app;

import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaService;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.infra.controller.app.file.AppFileController;
import cn.iocoder.yudao.module.infra.controller.app.file.vo.AppFileUploadReqVO;
import cn.iocoder.yudao.module.infra.framework.file.MediaBudget;
import cn.iocoder.yudao.module.infra.service.file.FileService;
import cn.iocoder.yudao.module.member.controller.app.social.AppSocialUserController;
import cn.iocoder.yudao.module.member.controller.app.social.vo.AppSocialWxaQrcodeReqVO;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.spring.data.connection.RedissonConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.InputStream;
import java.util.Base64;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AppMediaGuardTest {
    private static RedissonClient client;
    private static MediaBudget budget;

    @BeforeAll
    static void start() {
        String port = System.getenv("VERIFY_REDIS_PORT");
        if (port != null && port.matches("[0-9]+")) {
            Config config = new Config();
            config.useSingleServer().setAddress("redis://127.0.0.1:" + port);
            client = Redisson.create(config);
            var quotas = mock(PaidQuotaService.class);
            when(quotas.limit("qr")).thenReturn(2000);
            when(quotas.limit("presign")).thenReturn(600);
            when(quotas.limit("upload")).thenReturn(2048);
            budget = new MediaBudget(new StringRedisTemplate(new RedissonConnectionFactory(client)), quotas);
        }
    }

    @AfterAll
    static void stop() {
        if (client != null) {
            client.shutdown();
        }
    }

    @BeforeEach
    void tenant() {
        TenantContextHolder.setTenantId(ThreadLocalRandom.current().nextLong(1000000, Long.MAX_VALUE - 1));
    }

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    private void login(long id) {
        LoginUser user = new LoginUser();
        user.setUserType(UserTypeEnum.MEMBER.getValue());
        user.setId(id);
        SecurityFrameworkUtils.setLoginUser(user, new MockHttpServletRequest());
    }

    @Test
    void missingIdentityOrOversizeCannotReachRedis() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        MediaBudget guard = new MediaBudget(redis, mock(PaidQuotaService.class));
        assertThrows(ServiceException.class, () -> guard.upload(10));
        login(1);
        assertThrows(ServiceException.class, () -> guard.upload(8_388_609));
        assertThrows(ServiceException.class, guard::adminPresign);
        TenantContextHolder.clear();
        assertThrows(ServiceException.class, () -> guard.upload(10));
        verifyNoInteractions(redis);
    }

    @Test
    void contentNotClientMetadataDeterminesFormat() throws Exception {
        FileService service = mock(FileService.class);
        AppFileController controller = new AppFileController();
        ReflectionTestUtils.setField(controller, "mediaBudget", mock(MediaBudget.class));
        ReflectionTestUtils.setField(controller, "fileService", service);
        AppFileUploadReqVO req = new AppFileUploadReqVO();
        req.setFile(new MockMultipartFile("file", "photo.jpg", "image/jpeg", "not an image".getBytes()));
        assertThrows(ServiceException.class, () -> controller.uploadFile(req));
        verifyNoInteractions(service);
        byte[] png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        req.setFile(new MockMultipartFile("file", "name.html", "text/html", png));
        when(service.createFile(any(InputStream.class), eq((long) png.length), endsWith(".png"), isNull(), eq("image/png")))
                .thenAnswer(call -> {
                    assertArrayEquals(png, call.getArgument(0, InputStream.class).readAllBytes());
                    return "ok";
                });
        assertEquals("ok", controller.uploadFile(req).getData());
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "VERIFY_REDIS_PORT", matches = "[0-9]+")
    void reserveBytesAndCountAtomicallyAcrossAccounts() {
        login(1);
        for (int i = 0; i < 12; i++) budget.upload(8L << 20);
        assertEquals(429, assertThrows(ServiceException.class, () -> budget.upload(5L << 20)).getCode());
        for (int i = 0; i < 8; i++) budget.upload(1);
        assertEquals(429, assertThrows(ServiceException.class, () -> budget.upload(1)).getCode());
        login(2);
        budget.upload(1);
        tenant();
        login(1);
        budget.upload(1);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "VERIFY_REDIS_PORT", matches = "[0-9]+")
    void qrOnlyKnownPageAndBoundedAnonymousScene() {
        SocialClientApi api = mock(SocialClientApi.class);
        when(api.getWxaQrcode(any())).thenReturn(new byte[]{1});
        AppSocialUserController controller = new AppSocialUserController();
        ReflectionTestUtils.setField(controller, "socialClientApi", api);
        ReflectionTestUtils.setField(controller, "mediaBudget", budget);
        AppSocialWxaQrcodeReqVO req = new AppSocialWxaQrcodeReqVO();
        req.setScene("spm=0.1.0.1.1");
        req.setPath("other");
        assertThrows(ServiceException.class, () -> controller.getWxaQrcode(req));
        req.setPath("pages/index/index");
        for (int i = 0; i < 5; i++) controller.getWxaQrcode(req);
        assertEquals(429, assertThrows(ServiceException.class, () -> controller.getWxaQrcode(req)).getCode());
        verify(api, times(5)).getWxaQrcode(any());
    }
}
