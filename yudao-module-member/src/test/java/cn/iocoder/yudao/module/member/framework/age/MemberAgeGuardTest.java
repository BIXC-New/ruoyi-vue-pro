package cn.iocoder.yudao.module.member.framework.age;

import cn.iocoder.yudao.module.member.controller.app.auth.AppAuthController;
import cn.iocoder.yudao.module.member.controller.app.auth.vo.AppAuthRegisterReqVO;
import cn.iocoder.yudao.module.member.controller.app.user.AppMemberUserController;
import cn.iocoder.yudao.module.member.service.age.MemberAgeService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import static org.mockito.Mockito.*;

class MemberAgeGuardTest {
    @Test
    void targetNotRawUrlDeterminesAccess() throws Exception {
        var service = mock(MemberAgeService.class);
        var guard = new MemberAgeGuard(service);
        var request = new MockHttpServletRequest("GET", "/app-api/member/auth/login");
        var response = new MockHttpServletResponse();
        guard.preHandle(request, response, new HandlerMethod(new AppAuthController(), "register", AppAuthRegisterReqVO.class));
        guard.preHandle(request, response, new HandlerMethod(this, getClass().getDeclaredMethod("targetNotRawUrlDeterminesAccess")));
        verifyNoInteractions(service);
        guard.preHandle(request, response, new HandlerMethod(new AppMemberUserController(), "getUserInfo"));
        verifyNoInteractions(service);
        guard.preHandle(request, response, new HandlerMethod(this, getClass().getDeclaredMethod("purchase")));
        verify(service).requireVerified();
    }

    @MemberAgeGuard.Purchase
    public void purchase() {}
}
