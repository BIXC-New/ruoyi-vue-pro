package cn.iocoder.yudao.module.system.framework.browser;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.module.system.service.oauth2.OAuth2TokenService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.util.Collections;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.*;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

@Component
public class BrowserAuthPolicy {

    public static final String MARKER = "X-Browser-Auth";
    private static final String STATE = BrowserAuthPolicy.class.getName() + ".state";
    private static final Duration SESSION_TTL = Duration.ofDays(7);
    private final StringRedisTemplate redis;
    private final OAuth2TokenService tokens;
    private final WebProperties web;
    private final boolean enabled;

    public BrowserAuthPolicy(StringRedisTemplate redis, OAuth2TokenService tokens, WebProperties web,
                             @Value("${yudao.security.browser-refresh-cookie-enabled:false}") boolean enabled) {
        this.redis = redis;
        this.tokens = tokens;
        this.web = web;
        this.enabled = enabled;
    }

    record State(String cookie, String path, long tenant, boolean admin) {
        String key(String id) {
            return "browser-refresh:v1:" + (admin ? "a:" : "m:") + tenant + ":" + id;
        }
    }

    void authorize(HttpServletRequest request, boolean admin) {
        var markers = Collections.list(request.getHeaders(MARKER));
        if (markers.isEmpty()) {
            return;
        }
        if (!enabled || markers.size() != 1 || !"1".equals(markers.get(0)) || !sameHttpsOrigin(request)) {
            throw exception(FORBIDDEN);
        }
        Long tenant = TenantContextHolder.getTenantId();
        if (tenant == null || TenantContextHolder.isIgnore()) {
            throw exception(FORBIDDEN);
        }
        String prefix = admin ? web.getAdminApi().getPrefix() : web.getAppApi().getPrefix();
        request.setAttribute(STATE, new State(admin ? "__Secure-mx_admin_refresh" : "__Secure-mx_member_refresh",
                request.getContextPath() + prefix + (admin ? "/system/auth" : "/member/auth"), tenant, admin));
    }

    static boolean sameHttpsOrigin(HttpServletRequest request) {
        var origins = Collections.list(request.getHeaders(HttpHeaders.ORIGIN));
        if (!request.isSecure() || !"https".equalsIgnoreCase(request.getScheme()) || origins.size() != 1) {
            return false;
        }
        try {
            URI origin = URI.create(origins.get(0));
            int port = origin.getPort() == -1 ? 443 : origin.getPort();
            return "https".equalsIgnoreCase(origin.getScheme()) && origin.getHost() != null
                    && origin.getRawUserInfo() == null && origin.getRawQuery() == null && origin.getRawFragment() == null
                    && origin.getRawPath().isEmpty() && origin.getHost().equalsIgnoreCase(request.getServerName())
                    && port == request.getServerPort();
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    static State state(HttpServletRequest request) {
        Object value = request.getAttribute(STATE);
        return value instanceof State data ? data : null;
    }

    private String take(HttpServletRequest request, State state) {
        Cookie[] cookies = request.getCookies();
        String id = null;
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (state.cookie.equals(cookie.getName())) {
                    if (id != null || cookie.getValue() == null || !cookie.getValue().matches("[0-9a-f]{32}")) {
                        throw exception(UNAUTHORIZED);
                    }
                    id = cookie.getValue();
                }
            }
        }
        return id == null ? null : redis.opsForValue().getAndDelete(state.key(id));
    }

    public String refreshInput(HttpServletRequest request, String nativeToken) {
        State state = state(request);
        if (state == null) {
            if (nativeToken == null || nativeToken.isBlank()) {
                throw exception(BAD_REQUEST);
            }
            return nativeToken;
        }
        if (nativeToken != null) {
            throw exception(BAD_REQUEST);
        }
        String refresh = take(request, state);
        if (refresh == null) {
            throw exception(UNAUTHORIZED);
        }
        return refresh;
    }

    void issue(HttpServletRequest request, HttpServletResponse response, BrowserRefreshToken login) {
        State state = state(request);
        if (state == null || login.getRefreshToken() == null) {
            return;
        }
        // Token never leaves the server in browser mode. JSON serialization omits the cleared field.
        String token = login.getRefreshToken();
        login.omitBrowserRefreshToken();
        String id = UUID.randomUUID().toString().replace("-", "");
        redis.opsForValue().set(state.key(id), token, SESSION_TTL);
        write(response, state, id, null);
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        State state = state(request);
        if (state != null) {
            write(response, state, "", Duration.ZERO);
            String token = take(request, state);
            if (token != null) {
                tokens.revokeBrowserRefresh(token, state.tenant, state.admin);
            }
        }
    }

    private static void write(HttpServletResponse response, State state, String value, Duration maxAge) {
        var cookie = ResponseCookie.from(state.cookie, value).path(state.path)
                .secure(true).httpOnly(true).sameSite("Strict");
        if (maxAge != null) {
            cookie.maxAge(maxAge);
        }
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.build().toString());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    }
}
