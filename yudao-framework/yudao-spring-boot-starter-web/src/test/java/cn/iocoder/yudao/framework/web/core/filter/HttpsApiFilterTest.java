package cn.iocoder.yudao.framework.web.core.filter;

import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.config.YudaoWebAutoConfiguration;
import cn.iocoder.yudao.framework.web.core.util.CredentialRequests;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class HttpsApiFilterTest {

    @Test
    void refusesInsecureApiEvenWithClientSuppliedForwardedHeader() throws Exception {
        HttpsApiFilter filter = new HttpsApiFilter(new WebProperties(), true);
        for (String path : new String[]{"/admin-api/system/auth/login", "/app-api/member/auth/login"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
            request.addHeader("X-Forwarded-Proto", "https");
            request.addHeader("Forwarded", "proto=https");
            request.addHeader("X-Request-ID", "untrusted");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertEquals(403, response.getStatus());
            assertEquals("no-store", response.getHeader("Cache-Control"));
            assertNull(chain.getRequest());
            String traceId = response.getHeader("X-Request-ID");
            assertNotNull(traceId);
            assertEquals(CredentialRequests.traceId(request), traceId);
            assertFalse("untrusted".equals(traceId));
        }
    }

    @Test
    void allowsHttpsAndDoesNotBlockNonApiHealthCheck() throws Exception {
        HttpsApiFilter filter = new HttpsApiFilter(new WebProperties(), true);
        MockHttpServletRequest api = new MockHttpServletRequest("POST", "/app-api/member/auth/login");
        api.setSecure(true);
        MockFilterChain https = new MockFilterChain();
        filter.doFilter(api, new MockHttpServletResponse(), https);
        assertNotNull(https.getRequest());

        MockFilterChain health = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET", "/actuator/health"), new MockHttpServletResponse(), health);
        assertNotNull(health.getRequest());
    }

    @Test
    void productionAndTrialCannotDisableHttpsThroughBooleanOverride() throws Exception {
        YudaoWebAutoConfiguration config = new YudaoWebAutoConfiguration();
        WebProperties properties = new WebProperties();
        for (String profile : new String[]{"prod", "production", "staging", "trial", "release"}) {
            MockEnvironment environment = new MockEnvironment();
            environment.setActiveProfiles(profile);
            assertEquals(403, statusForHttp(config.httpsApiFilter(properties, environment).getFilter()), profile);
        }
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        assertEquals(200, statusForHttp(config.httpsApiFilter(properties, dev).getFilter()));
        properties.setRequireHttps(true);
        assertEquals(403, statusForHttp(config.httpsApiFilter(properties, dev).getFilter()));
    }

    private int statusForHttp(HttpsApiFilter filter) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin-api/system/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertNotNull(response.getHeader("X-Request-ID"));
        return response.getStatus();
    }

}
