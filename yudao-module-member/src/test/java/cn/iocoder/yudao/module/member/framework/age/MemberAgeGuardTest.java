package cn.iocoder.yudao.module.member.framework.age;

import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.module.member.controller.app.auth.AppAuthController;
import cn.iocoder.yudao.module.member.controller.app.auth.vo.AppAuthRegisterReqVO;
import cn.iocoder.yudao.module.member.controller.app.user.AppMemberUserController;
import cn.iocoder.yudao.module.member.service.age.MemberAgeService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MemberAgeGuardTest {
    @Test
    void targetNotRawUrlDeterminesAccess() throws Exception {
        var service = mock(MemberAgeService.class);
        var guard = new MemberAgeGuard(new WebProperties(), service);
        var request = new MockHttpServletRequest("GET", "/app-api/member/auth/login");
        var response = new MockHttpServletResponse();
        guard.preHandle(request, response, new HandlerMethod(new AppAuthController(), "register", AppAuthRegisterReqVO.class));
        guard.preHandle(request, response, new HandlerMethod(this, getClass().getDeclaredMethod("targetNotRawUrlDeterminesAccess")));
        verifyNoInteractions(service);
        guard.preHandle(request, response, new HandlerMethod(new AppMemberUserController(), "getUserInfo"));
        verify(service).requireVerified();
    }

    @Test
    void allowOnlyKnownCallbacksAndPolicyTitles() {
        var request = new MockHttpServletRequest();
        String module = "cn.iocoder.yudao.module.";
        String order = module + "trade.controller.app.order.AppTradeOrderController";
        assertTrue(MemberAgeGuard.exempt(order, "updateOrderPaid", request));
        assertFalse(MemberAgeGuard.exempt(order, "createOrder", request));
        String social = module + "member.controller.app.social.AppSocialUserController";
        assertTrue(MemberAgeGuard.exempt(social, "getSubscribeTemplateList", request));
        assertFalse(MemberAgeGuard.exempt(social, "getSocialUser", request));
        String article = module + "promotion.controller.app.article.AppArticleController";
        request.addParameter("title", "用户协议");
        assertTrue(MemberAgeGuard.exempt(article, "getArticle", request));
        request.addParameter("id", "1");
        assertFalse(MemberAgeGuard.exempt(article, "getArticle", request));
    }
}
