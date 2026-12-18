package cn.iocoder.yudao.module.member.controller.app.auth;

import cn.iocoder.yudao.framework.common.biz.system.oauth2.OAuth2TokenCommonApi;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.dto.OAuth2AccessTokenCheckRespDTO;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.config.SecurityProperties;
import cn.iocoder.yudao.framework.security.core.filter.TokenAuthenticationFilter;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import cn.iocoder.yudao.module.member.controller.app.auth.vo.AppAuthSmsSendReqVO;
import cn.iocoder.yudao.module.member.controller.app.auth.vo.AppAuthSmsValidateReqVO;
import cn.iocoder.yudao.module.member.service.auth.MemberAuthService;
import cn.iocoder.yudao.module.system.controller.admin.auth.AdminLoginCaptchaController;
import cn.iocoder.yudao.module.system.controller.admin.auth.AuthController;
import cn.iocoder.yudao.module.system.controller.admin.auth.vo.AuthSmsSendReqVO;
import cn.iocoder.yudao.module.system.framework.captcha.core.PasswordLoginCaptcha;
import cn.iocoder.yudao.module.system.service.auth.AdminAuthService;
import com.anji.captcha.model.vo.CaptchaVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.function.Consumer;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.UNAUTHORIZED;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LoginChallengePolicyTest {
    private final OAuth2TokenCommonApi tokens = mock(OAuth2TokenCommonApi.class);
    private final PasswordLoginCaptcha captcha = mock(PasswordLoginCaptcha.class);
    private final AdminAuthService adminService = mock(AdminAuthService.class);
    private final MemberAuthService memberService = mock(MemberAuthService.class);
    private final AuthController admin = new AuthController();
    private final AppAuthController member = new AppAuthController();
    private final AdminLoginCaptchaController adminCaptcha = new AdminLoginCaptchaController(captcha);
    private final MemberLoginCaptchaController memberCaptcha = new MemberLoginCaptchaController(captcha);

    LoginChallengePolicyTest() {
        ReflectionTestUtils.setField(admin, "authService", adminService);
        ReflectionTestUtils.setField(member, "authService", memberService);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void signedInAdminCannotRequestLoginChallengesButCanRecoverAccount() throws Exception {
        run(UserTypeEnum.ADMIN, "valid", request -> {
            rejected(403, () -> adminCaptcha.get(new CaptchaVO(), request));
            rejected(403, () -> adminCaptcha.check(new CaptchaVO(), request));
            rejected(403, () -> admin.sendLoginSmsCode(new AuthSmsSendReqVO().setScene(21)));
            verifyNoInteractions(captcha, adminService);
            AuthSmsSendReqVO reset = new AuthSmsSendReqVO().setScene(23);
            admin.sendLoginSmsCode(reset);
            verify(adminService).sendSmsCode(reset);
        });
    }

    @Test
    void signedInMemberCannotGetOrCheckLoginChallengesButCanManageAccount() throws Exception {
        run(UserTypeEnum.MEMBER, "valid", request -> {
            rejected(403, () -> memberCaptcha.get(new CaptchaVO(), request));
            rejected(403, () -> memberCaptcha.check(new CaptchaVO(), request));
            rejected(403, () -> member.sendSmsCode(new AppAuthSmsSendReqVO().setScene(1)));
            rejected(403, () -> member.validateSmsCode(new AppAuthSmsValidateReqVO().setScene(1)));
            verifyNoInteractions(captcha, memberService);
            for (int scene : new int[]{2, 3, 4, 6}) {
                AppAuthSmsSendReqVO send = new AppAuthSmsSendReqVO().setScene(scene);
                AppAuthSmsValidateReqVO verifyCode = new AppAuthSmsValidateReqVO().setScene(scene);
                member.sendSmsCode(send);
                member.validateSmsCode(verifyCode);
                verify(memberService).sendSmsCode(9L, send);
                verify(memberService).validateSmsCode(9L, verifyCode);
            }
        });
    }

    @Test
    void expiredAccessTokenDoesNotBlockReauthentication() throws Exception {
        run(UserTypeEnum.ADMIN, "expired", request -> {
            CaptchaVO input = new CaptchaVO();
            adminCaptcha.get(input, request);
            adminCaptcha.check(input, request);
            verify(captcha).get(PasswordLoginCaptcha.Audience.ADMIN, input, request);
            verify(captcha).check(PasswordLoginCaptcha.Audience.ADMIN, input, request);
            AuthSmsSendReqVO login = new AuthSmsSendReqVO().setScene(21);
            admin.sendLoginSmsCode(login);
            verify(adminService).sendSmsCode(login);
        });
    }

    @Test
    void anonymousMemberCanRequestLoginAndRegistrationButNotAccountChanges() throws Exception {
        run(UserTypeEnum.MEMBER, null, request -> {
            CaptchaVO input = new CaptchaVO();
            memberCaptcha.get(input, request);
            memberCaptcha.check(input, request);
            verify(captcha).get(PasswordLoginCaptcha.Audience.MEMBER, input, request);
            verify(captcha).check(PasswordLoginCaptcha.Audience.MEMBER, input, request);
            for (int scene : new int[]{1, 4, 5}) {
                AppAuthSmsSendReqVO sms = new AppAuthSmsSendReqVO().setScene(scene);
                member.sendSmsCode(sms);
                verify(memberService).sendSmsCode(null, sms);
            }
            rejected(403, () -> member.sendSmsCode(new AppAuthSmsSendReqVO().setScene(2)));
            rejected(403, () -> member.sendSmsCode(new AppAuthSmsSendReqVO().setScene(3)));
            rejected(403, () -> member.sendSmsCode(new AppAuthSmsSendReqVO().setScene(6)));
            verifyNoMoreInteractions(memberService);
        });
    }

    @Test
    void endpointsRejectForeignAndDisabledScenesBeforeSmsDispatch() {
        for (int scene : new int[]{1, 2, 3, 4, 5, 22, 99}) {
            rejected(400, () -> admin.sendLoginSmsCode(new AuthSmsSendReqVO().setScene(scene)));
        }
        for (int scene : new int[]{21, 22, 23, 99}) {
            rejected(400, () -> member.sendSmsCode(new AppAuthSmsSendReqVO().setScene(scene)));
            rejected(400, () -> member.validateSmsCode(new AppAuthSmsValidateReqVO().setScene(scene)));
        }
        verifyNoInteractions(memberService, adminService);
    }

    private void run(UserTypeEnum userType, String token, Consumer<MockHttpServletRequest> assertion) throws Exception {
        SecurityContextHolder.clearContext();
        MockHttpServletRequest request = new MockHttpServletRequest();
        WebFrameworkUtils.setLoginUserType(request, userType.getValue());
        if (token != null) {
            request.addHeader("Authorization", "Bearer " + token);
        }
        when(tokens.checkAccessToken("valid")).thenReturn(new OAuth2AccessTokenCheckRespDTO()
                .setUserId(9L).setUserType(userType.getValue()).setTenantId(1L));
        when(tokens.checkAccessToken("expired")).thenThrow(exception(UNAUTHORIZED));
        TokenAuthenticationFilter filter = new TokenAuthenticationFilter(new SecurityProperties(), null,
                tokens, new MockEnvironment());
        filter.doFilter(request, new MockHttpServletResponse(), (req, resp) -> {
            assertion.accept(request);
            request.setAttribute("tested", true);
        });
        assertEquals(Boolean.TRUE, request.getAttribute("tested"));
    }

    private static void rejected(int code, Executable action) {
        assertEquals(code, assertThrows(ServiceException.class, action).getCode());
    }
}
