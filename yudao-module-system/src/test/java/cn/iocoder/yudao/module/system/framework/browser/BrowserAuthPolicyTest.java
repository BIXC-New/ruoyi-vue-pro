package cn.iocoder.yudao.module.system.framework.browser;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.module.system.controller.admin.auth.vo.AuthLoginRespVO;
import cn.iocoder.yudao.module.system.service.oauth2.OAuth2TokenService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BrowserAuthPolicyTest {
    @AfterEach
    void clear() {
        TenantContextHolder.clear();
    }

    @Test
    void refusesDisabledInsecureMissingAndForeignOrigin() {
        TenantContextHolder.setTenantId(7L);
        var request = browser("https://mall.example");
        assertThrows(ServiceException.class, () -> new BrowserAuthPolicy(null, null, null, false)
                .authorize(request, true));
        var enabled = new BrowserAuthPolicy(null, null, new WebProperties(), true);
        for (String origin : new String[]{null, "http://mall.example", "https://other.example",
                "https://mall.example:8443", "https://mall.example/other", "null"}) {
            assertThrows(ServiceException.class, () -> enabled.authorize(browser(origin), true));
        }
        request.setSecure(false);
        request.setScheme("http");
        assertThrows(ServiceException.class, () -> enabled.authorize(request, true));
    }

    @Test
    @SuppressWarnings("unchecked")
    void refreshSingleUseAndBoundToScopeAndTenantAndLogoutRevokes() throws Exception {
        TenantContextHolder.setTenantId(7L);
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        var store = new HashMap<String, String>();
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(call -> {
            store.put(call.getArgument(0), call.getArgument(1));
            return null;
        })
                .when(values).set(anyString(), anyString(), any(Duration.class));
        when(values.getAndDelete(anyString())).thenAnswer(call -> store.remove(call.getArgument(0)));
        var oauth = mock(OAuth2TokenService.class);
        var policy = new BrowserAuthPolicy(redis, oauth, new WebProperties(), true);
        var request = browser("https://mall.example");
        policy.authorize(request, true);
        var response = new MockHttpServletResponse();
        var login = new AuthLoginRespVO().setRefreshToken("synthetic-server-secret");
        policy.issue(request, response, login);
        assertFalse(new ObjectMapper().valueToTree(login).has("refreshToken"));
        var setCookie = response.getHeader("Set-Cookie");
        assertTrue(setCookie.contains("Secure") && setCookie.contains("HttpOnly") && setCookie.contains("SameSite=Strict"));
        assertTrue(setCookie.contains("Path=/admin-api/system/auth"));
        assertFalse(setCookie.contains("Domain") || setCookie.contains("synthetic-server-secret"));
        var parts = setCookie.substring(0, setCookie.indexOf(';')).split("=", 2);
        request.setCookies(new Cookie(parts[0], parts[1]));
        var member = browser("https://mall.example");
        member.setCookies(new Cookie("__Secure-mx_member_refresh", parts[1]));
        policy.authorize(member, false);
        assertThrows(ServiceException.class, () -> policy.refreshInput(member, null));
        TenantContextHolder.setTenantId(8L);
        policy.authorize(request, true);
        assertThrows(ServiceException.class, () -> policy.refreshInput(request, null));
        TenantContextHolder.setTenantId(7L);
        policy.authorize(request, true);
        assertThrows(ServiceException.class, () -> policy.refreshInput(request, "not-accepted"));
        assertEquals("synthetic-server-secret", policy.refreshInput(request, null));
        assertThrows(ServiceException.class, () -> policy.refreshInput(request, null));

        var nextResponse = new MockHttpServletResponse();
        policy.issue(request, nextResponse, new AuthLoginRespVO().setRefreshToken("synthetic-server-secret"));
        var next = nextResponse.getHeader("Set-Cookie").split(";", 2)[0].split("=", 2);
        assertNotEquals(parts[1], next[1]);
        request.setCookies(new Cookie(next[0], next[1]));
        var logout = new MockHttpServletResponse();
        policy.logout(request, logout);
        assertTrue(logout.getHeader("Set-Cookie").contains("Max-Age=0"));
        verify(oauth).revokeBrowserRefresh("synthetic-server-secret", 7L, true);
        assertThrows(ServiceException.class, () -> policy.refreshInput(request, null));
        assertEquals("native-fixture", policy.refreshInput(new MockHttpServletRequest(), "native-fixture"));
    }

    private static MockHttpServletRequest browser(String origin) {
        var request = new MockHttpServletRequest();
        request.setScheme("https");
        request.setSecure(true);
        request.setServerName("mall.example");
        request.setServerPort(443);
        request.addHeader(BrowserAuthPolicy.MARKER, "1");
        if (origin != null) {
            request.addHeader("Origin", origin);
        }
        return request;
    }
}
