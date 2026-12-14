package cn.iocoder.yudao.framework.web.core.handler;

import cn.iocoder.yudao.framework.apilog.core.filter.ApiAccessLogFilter;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiAccessLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiErrorLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiAccessLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiErrorLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.core.util.CredentialRequests;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@ExtendWith(OutputCaptureExtension.class)
class CredentialLoggingTest {

    private static final String MARKER = "SYNTHETIC_TEST_SECRET_6345872";

    @BeforeEach
    void initWebProperties() {
        new WebFrameworkUtils(new WebProperties());
    }

    @Test
    void authenticationLogKeepsStatusButNoBodiesOrResultMessage() throws Exception {
        MockHttpServletRequest request = request("/admin-api/system/auth/login");
        ApiAccessLogCommonApi logApi = mock(ApiAccessLogCommonApi.class);
        ApiAccessLogFilter filter = new ApiAccessLogFilter(new WebProperties(), "test", logApi);
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                WebFrameworkUtils.setCommonResult(request, CommonResult.error(401, MARKER)));

        ArgumentCaptor<ApiAccessLogCreateReqDTO> log = ArgumentCaptor.forClass(ApiAccessLogCreateReqDTO.class);
        verify(logApi).createApiAccessLogAsync(log.capture());
        assertEquals(401, log.getValue().getResultCode());
        assertNull(log.getValue().getRequestParams());
        assertNull(log.getValue().getResponseBody());
        assertEquals("", log.getValue().getResultMsg());
    }

    @Test
    void rejectedCredentialsNeverReachExceptionMessageOrConsole(CapturedOutput output) {
        MockHttpServletRequest request = request("/app-api/member/user/reset-password");
        ApiErrorLogCommonApi api = mock(ApiErrorLogCommonApi.class);
        GlobalExceptionHandler handler = new GlobalExceptionHandler("test", api);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            BindException violation = new BindException(new Object(), "credential");
            violation.addError(new FieldError("credential", "password", MARKER, false, null, null, MARKER));
            assertFalse(handler.bindExceptionHandler(violation).getMsg().contains(MARKER));
            HttpMessageNotReadableException parse = new HttpMessageNotReadableException(MARKER,
                    new IllegalArgumentException(MARKER), mock(HttpInputMessage.class));
            assertFalse(handler.methodArgumentTypeInvalidFormatExceptionHandler(parse).getMsg().contains(MARKER));
            handler.defaultExceptionHandler(request, new IllegalArgumentException(MARKER, parse));
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
        ArgumentCaptor<ApiErrorLogCreateReqDTO> log = ArgumentCaptor.forClass(ApiErrorLogCreateReqDTO.class);
        verify(api).createApiErrorLogAsync(log.capture());
        assertEquals("", log.getValue().getRequestParams());
        assertEquals("", log.getValue().getExceptionRootCauseMessage());
        assertEquals("", log.getValue().getExceptionStackTrace());
        assertFalse(log.getValue().getExceptionMessage().contains(MARKER));
        assertFalse(output.getAll().contains(MARKER));
    }

    @Test
    void ageProfileWritesAndPortraitDetailAreTreatedAsSensitive(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/app-api/member/user/complete-age-profile");
        request.setContentType("application/json");
        request.setContent(("{\"birthday\":\"" + MARKER + "\",\"sex\":2}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        ApiAccessLogCommonApi logApi = mock(ApiAccessLogCommonApi.class);
        new ApiAccessLogFilter(new WebProperties(), "test", logApi)
                .doFilter(request, new MockHttpServletResponse(), (req, res) ->
                        WebFrameworkUtils.setCommonResult(request, CommonResult.error(400, MARKER)));

        ArgumentCaptor<ApiAccessLogCreateReqDTO> log = ArgumentCaptor.forClass(ApiAccessLogCreateReqDTO.class);
        verify(logApi).createApiAccessLogAsync(log.capture());
        assertNull(log.getValue().getRequestParams());
        assertEquals("", log.getValue().getResultMsg());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            HttpMessageNotReadableException parse = new HttpMessageNotReadableException(MARKER,
                    new IllegalArgumentException(MARKER), mock(HttpInputMessage.class));
            var handler = new GlobalExceptionHandler("test", mock(ApiErrorLogCommonApi.class));
            assertFalse(handler.methodArgumentTypeInvalidFormatExceptionHandler(parse).getMsg().contains(MARKER));
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
        assertFalse(output.getAll().contains(MARKER));
        assertTrue(CredentialRequests.isSensitive(request("/admin-api/statistics/member-portrait/get")));
        assertFalse(CredentialRequests.isSensitive(request("/admin-api/statistics/member-portrait/page")));
    }

    private MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        request.setContentType("application/json");
        request.setContent(("{\"password\":\"" + MARKER + "\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        request.addParameter("captchaVerification", MARKER);
        return request;
    }

}
