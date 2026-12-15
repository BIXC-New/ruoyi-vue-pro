package cn.iocoder.yudao.module.member.controller.app.auth;

import cn.iocoder.yudao.module.member.service.auth.MemberAuthService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemberRefreshTransportTest {
    @Test
    void memberRefreshRequiresJsonBody() throws Exception {
        var service = mock(MemberAuthService.class);
        var controller = new AppAuthController();
        ReflectionTestUtils.setField(controller, "authService", service);
        ReflectionTestUtils.setField(controller, "browserAuthPolicy",
                new cn.iocoder.yudao.module.system.framework.browser.BrowserAuthPolicy(null, null, null, false));
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        String path = "/member/auth/refresh-token";
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).param("refreshToken", "fixture"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"fixture\"}"))
                .andExpect(status().isOk());
        verify(service).refreshToken("fixture");
    }
}
