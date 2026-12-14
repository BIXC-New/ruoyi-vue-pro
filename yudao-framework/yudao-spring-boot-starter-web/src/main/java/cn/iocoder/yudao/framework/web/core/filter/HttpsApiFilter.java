package cn.iocoder.yudao.framework.web.core.filter;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.core.util.CredentialRequests;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;

/** Reject insecure API requests before reading the body. Only the trusted connector sets isSecure. */
@Slf4j
public final class HttpsApiFilter extends OncePerRequestFilter {

    private final String adminPrefix;
    private final String appPrefix;
    private final boolean requireHttps;

    public HttpsApiFilter(WebProperties webProperties, boolean requireHttps) {
        this.adminPrefix = webProperties.getAdminApi().getPrefix();
        this.appPrefix = webProperties.getAppApi().getPrefix();
        this.requireHttps = requireHttps;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        boolean sensitive = CredentialRequests.isSensitive(request);
        if (sensitive) {
            response.setHeader(CredentialRequests.REQUEST_ID_HEADER, CredentialRequests.traceId(request));
            response.setHeader("Cache-Control", "no-store");
        }
        if (requireHttps && !request.isSecure() && (matchesApi(path, adminPrefix) || matchesApi(path, appPrefix))) {
            if (sensitive) {
                log.warn("[credentialRequest] rejected traceId={} result=TLS_REQUIRED",
                        CredentialRequests.traceId(request));
            }
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setHeader("Cache-Control", "no-store");
            ServletUtils.writeJSON(response, CommonResult.error(403, "HTTPS required"));
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean matchesApi(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

}
