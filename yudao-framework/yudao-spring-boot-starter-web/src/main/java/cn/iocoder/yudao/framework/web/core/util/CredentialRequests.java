package cn.iocoder.yudao.framework.web.core.util;

import cn.iocoder.yudao.framework.common.util.monitor.TracerUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.util.UrlPathHelper;

import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 认证及敏感个人资料接口不记录正文，包括验证码、生日及尚未通过解析或校验的输入。
 * 不依赖已匹配的 Controller，防止解析失败时绕过日志保护。
 */
public final class CredentialRequests {

    public static final String REQUEST_ID_HEADER = "X-Request-ID";

    private static final String REQUEST_ID_ATTRIBUTE = CredentialRequests.class.getName() + ".ID";
    private static final Pattern AUTH_PATH = Pattern.compile("(?:^|/)(?:system|member)/auth(?:/|$)");
    private static final Set<String> OTHER_CREDENTIAL_PATHS = Set.of(
            "/system/user/profile/update-password", "/system/user/update-password",
            "/system/user/create", "/system/user/import", "/system/tenant/create",
            "/member/user/update-password", "/member/user/reset-password", "/member/user/update",
            "/member/user/age-status", "/member/user/complete-age-profile", "/statistics/member-portrait/get",
            "/system/oauth2/token", "/system/oauth2/open/token");

    private CredentialRequests() {
    }

    /** Created by the service, never derived from a caller-supplied header. */
    public static String traceId(HttpServletRequest request) {
        if (request == null || !isSensitive(request)) {
            return TracerUtils.getTraceId();
        }
        Object existing = request.getAttribute(REQUEST_ID_ATTRIBUTE);
        if (existing instanceof String id) {
            return id;
        }
        String id = UUID.randomUUID().toString();
        request.setAttribute(REQUEST_ID_ATTRIBUTE, id);
        return id;
    }

    public static boolean isSensitive(HttpServletRequest request) {
        if (request == null || request.getRequestURI() == null) {
            return false;
        }
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        path = path.replaceFirst("/+$", "");
        return AUTH_PATH.matcher(path).find() || OTHER_CREDENTIAL_PATHS.stream().anyMatch(path::endsWith);
    }

}
