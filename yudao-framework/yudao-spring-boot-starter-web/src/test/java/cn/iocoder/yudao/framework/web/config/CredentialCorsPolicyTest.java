package cn.iocoder.yudao.framework.web.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.CorsFilter;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CredentialCorsPolicyTest {

    private final YudaoWebAutoConfiguration config = new YudaoWebAutoConfiguration();
    private final WebProperties web = new WebProperties();

    @Test
    void keepsSameOriginAndOnlyAllowsExplicitHttpsOriginsForCrossOrigin() throws Exception {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertEquals(403, preflight(config.corsFilterBean(web, prod).getFilter(), "https://mall.example.com").getStatus());
        web.setCorsAllowedOrigins(List.of("https://mall.example.com"));
        CorsFilter filter = config.corsFilterBean(web, prod).getFilter();
        MockHttpServletResponse allow = preflight(filter, "https://mall.example.com");
        assertEquals(200, allow.getStatus());
        assertEquals("https://mall.example.com", allow.getHeader("Access-Control-Allow-Origin"));
        assertNull(allow.getHeader("Access-Control-Allow-Credentials"));
        assertEquals(403, preflight(filter, "https://other.example.com").getStatus());

        MockHttpServletRequest same = new MockHttpServletRequest("GET", "/app-api/member/auth/login");
        same.setScheme("https");
        same.setSecure(true);
        same.setServerName("api.example.com");
        same.setServerPort(443);
        same.addHeader("Origin", "https://api.example.com");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(same, response, new MockFilterChain());
        assertEquals(200, response.getStatus());
    }

    @Test
    void refusesWildcardAndInsecureProductionAllowlist() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        for (String invalid : List.of("*", "https://*.example.com", "http://localhost:8080", "https://mall.example.com/a")) {
            web.setCorsAllowedOrigins(List.of(invalid));
            assertThrows(IllegalArgumentException.class, () -> config.corsFilterBean(web, prod), invalid);
        }
    }

    @Test
    void permitsLocalDevelopmentPortsButNotRemoteDevSitesByDefault() throws Exception {
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        CorsFilter filter = config.corsFilterBean(web, dev).getFilter();
        assertEquals(200, preflight(filter, "http://127.0.0.1:5173").getStatus());
        assertEquals(403, preflight(filter, "http://192.0.2.23:5173").getStatus());
    }

    private MockHttpServletResponse preflight(CorsFilter filter, String origin) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/app-api/member/auth/login");
        request.setScheme("https");
        request.setServerName("api.example.com");
        request.setServerPort(443);
        request.addHeader("Origin", origin);
        request.addHeader("Access-Control-Request-Method", "POST");
        request.addHeader("Access-Control-Request-Headers", "authorization,content-type,tenant-id,x-mall-language");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

}
