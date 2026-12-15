package cn.iocoder.yudao.module.system.controller.admin.social;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.system.controller.admin.social.vo.user.SocialUserBindReqVO;
import cn.iocoder.yudao.module.system.service.social.SocialUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SocialUserBindingPolicyTest {
    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void bindsOnlyToAuthenticatedAdminSession() {
        var service = mock(SocialUserService.class);
        var controller = new SocialUserController();
        ReflectionTestUtils.setField(controller, "socialUserService", service);
        var input = new SocialUserBindReqVO(10, "fixture-code", "fixture-state");
        assertEquals(401, assertThrows(ServiceException.class, () -> controller.socialBind(input)).getCode());
        authenticate(UserTypeEnum.MEMBER);
        assertEquals(403, assertThrows(ServiceException.class, () -> controller.socialBind(input)).getCode());
        verifyNoInteractions(service);
        authenticate(UserTypeEnum.ADMIN);
        assertTrue(controller.socialBind(input).getData());
        verify(service).bindSocialUser(argThat(req -> req.getUserId().equals(47L)
                && req.getUserType().equals(UserTypeEnum.ADMIN.getValue())
                && req.getCode().equals("fixture-code")));
    }

    private static void authenticate(UserTypeEnum type) {
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(47L).setUserType(type.getValue()).setTenantId(1L),
                new MockHttpServletRequest());
    }
}
