package cn.iocoder.yudao.module.member.controller.app.auth;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.web.core.util.MallAppWechatCompatibility;
import cn.iocoder.yudao.module.member.controller.app.auth.vo.*;
import cn.iocoder.yudao.module.member.controller.app.social.AppSocialUserController;
import cn.iocoder.yudao.module.member.controller.app.user.AppMemberUserController;
import cn.iocoder.yudao.module.member.service.auth.MemberAuthService;
import cn.iocoder.yudao.module.system.enums.social.SocialTypeEnum;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MallAppWechatAuthGuardTest {
    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void newAndInvalidKeysRefuseBeforeAuthProviderOrMemberOperations() {
        var auth = mock(MemberAuthService.class);
        var controller = new AppAuthController();
        ReflectionTestUtils.setField(controller, "authService", auth);
        for (var key : new String[]{"registered-fixture", "unknown-fixture", ""}) {
            request(key);
            deny(() -> controller.weixinMiniAppLogin(new AppAuthWeixinMiniAppLoginReqVO()));
            deny(() -> controller.createWeixinMpJsapiSignature("https://fixture.invalid"));
            var login = AppAuthLoginReqVO.builder().socialType(SocialTypeEnum.WECHAT_MINI_PROGRAM.getType()).build();
            deny(() -> controller.login(login));
            deny(() -> new AppMemberUserController().updateUserMobileByWeixin(null));
            deny(() -> new AppSocialUserController().getWxaQrcode(null));
            deny(() -> new AppSocialUserController().getSocialUser(SocialTypeEnum.WECHAT_MP.getType()));
        }
        verifyNoInteractions(auth);
    }

    @Test
    void ordinaryAuthenticationAndUnmarkedLegacyKeepExistingServicePath() {
        var auth = mock(MemberAuthService.class);
        var controller = new AppAuthController();
        ReflectionTestUtils.setField(controller, "authService", auth);
        var password = new AppAuthLoginReqVO();
        var sms = new AppAuthSmsLoginReqVO();
        request("registered-fixture");
        controller.login(password);
        controller.smsLogin(sms);
        verify(auth).login(password);
        verify(auth).smsLogin(sms);

        var legacy = new AppAuthWeixinMiniAppLoginReqVO();
        request(null);
        controller.weixinMiniAppLogin(legacy);
        verify(auth).weixinMiniAppLogin(legacy);
    }

    private static void deny(org.junit.jupiter.api.function.Executable operation) {
        assertEquals(MallAppWechatCompatibility.WECHAT_APP_NOT_READY.getCode(),
                assertThrows(ServiceException.class, operation).getCode());
    }

    private static void request(String key) {
        var request = new MockHttpServletRequest();
        if (key != null) {
            request.addHeader(MallAppWechatCompatibility.HEADER, key);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}
