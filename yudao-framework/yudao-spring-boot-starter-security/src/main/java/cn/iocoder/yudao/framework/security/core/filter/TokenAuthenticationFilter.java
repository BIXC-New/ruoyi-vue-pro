package cn.iocoder.yudao.framework.security.core.filter;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.OAuth2TokenCommonApi;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.dto.OAuth2AccessTokenCheckRespDTO;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import cn.iocoder.yudao.framework.security.config.SecurityProperties;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.security.core.util.ReportChannelCookies;
import cn.iocoder.yudao.framework.web.core.handler.GlobalExceptionHandler;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Token 过滤器，验证 token 的有效性
 * 验证通过后，获得 {@link LoginUser} 信息，并加入到 Spring Security 上下文
 *
 * @author 芋道源码
 */
@RequiredArgsConstructor
public class TokenAuthenticationFilter extends OncePerRequestFilter {

    private final SecurityProperties securityProperties;

    private final GlobalExceptionHandler globalExceptionHandler;

    private final OAuth2TokenCommonApi oauth2TokenApi;

    private final Environment environment;

    @jakarta.annotation.Resource
    private ChannelTicketApi channelTickets;

    private ChannelTicketApi.Audience audienceOf(String path, String method) {
        if ("GET".equals(method) && path.equals(environment.getProperty("yudao.websocket.path", "/ws"))) {
            return ChannelTicketApi.Audience.WS;
        }
        if ("GET".equals(method) && path.equals(environment.getProperty("yudao.sse.path", "/infra/sse") + "/connect")) {
            return ChannelTicketApi.Audience.SSE;
        }
        if (path.startsWith("/jmreport/")) {
            return ChannelTicketApi.Audience.JIMU;
        }
        if (path.startsWith("/drag/") || path.startsWith("/jimubi/")) {
            return ChannelTicketApi.Audience.BI;
        }
        if (path.startsWith("/ureport/")) {
            return ChannelTicketApi.Audience.UREPORT;
        }
        return null;
    }


    @Override
    @SuppressWarnings("NullableProblems")
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        ChannelTicketApi.Audience audience = audienceOf(path, request.getMethod());
        String token = SecurityFrameworkUtils.obtainAuthorization(request,
                securityProperties.getTokenHeader(), securityProperties.getTokenParameter());
        try {
            LoginUser loginUser = null;
            if (audience != null) {
                String grant = audience.report() ? ReportChannelCookies.read(request, audience) : request.getParameter("ticket");
                if (grant != null) {
                    if (audience.report() && !ReportChannelCookies.sameOrigin(request)) {
                        response.sendError(403);
                        return;
                    }
                    var session = channelTickets.redeem(audience, grant);
                    if (session == null) {
                        response.sendError(401);
                        return;
                    }
                    if (audience.report()) {
                        String marker = request.getHeader("X-Access-Token");
                        if (marker == null) {
                            marker = request.getParameter("token");
                        }
                        if (marker != null && !marker.equals("session." + session.getSessionId())) {
                            response.sendError(403);
                            return;
                        }
                    }
                    loginUser = principal(session);
                }
                response.setHeader("Referrer-Policy", "no-referrer");
                response.setHeader("Cache-Control", "no-store");
            }
            if (loginUser == null && StrUtil.isNotEmpty(token)) {
                Integer userType = WebFrameworkUtils.getLoginUserType(request);
                loginUser = buildLoginUserByToken(token, userType);
                if (loginUser == null && audience == null) {
                    loginUser = mockLoginUser(request, token, userType);
                }
            }
            if (audience != null && audience.report() && (loginUser == null
                    || !cn.iocoder.yudao.framework.common.enums.UserTypeEnum.ADMIN.getValue().equals(loginUser.getUserType()))) {
                response.sendError(403);
                return;
            }
            if (loginUser != null) {
                SecurityFrameworkUtils.setLoginUser(loginUser, request);
            }
        } catch (Throwable ex) {
            if (audience != null) {
                response.sendError(401);
                return;
            }
            CommonResult<?> result = globalExceptionHandler.allExceptionHandler(request, ex);
            ServletUtils.writeJSON(response, result);
            return;
        }

        // 继续过滤链
        chain.doFilter(request, response);
    }

    private LoginUser buildLoginUserByToken(String token, Integer userType) {
        try {
            OAuth2AccessTokenCheckRespDTO accessToken = oauth2TokenApi.checkAccessToken(token);
            if (accessToken == null) {
                return null;
            }
            // 用户类型不匹配，无权限
            // 注意：只有 /admin-api/* 和 /app-api/* 有 userType，才需要比对用户类型
            // 类似 WebSocket 的 /ws/* 连接地址，是不需要比对用户类型的
            if (userType != null
                    && ObjectUtil.notEqual(accessToken.getUserType(), userType)) {
                throw new AccessDeniedException("错误的用户类型");
            }
            // 构建登录用户
            return principal(accessToken);
        } catch (ServiceException serviceException) {
            // 校验 Token 不通过时，考虑到一些接口是无需登录的，所以直接返回 null 即可
            return null;
        }
    }

    private static LoginUser principal(OAuth2AccessTokenCheckRespDTO accessToken) {
            return new LoginUser().setSessionId(accessToken.getSessionId()).setId(accessToken.getUserId()).setUserType(accessToken.getUserType())
                    .setInfo(accessToken.getUserInfo()) // 额外的用户信息
                    .setTenantId(accessToken.getTenantId()).setScopes(accessToken.getScopes())
                    .setExpiresTime(accessToken.getExpiresTime());
    }

    /**
     * 模拟登录用户，方便日常开发调试
     *
     * 注意，在线上环境下，一定要关闭该功能！！！
     *
     * @param request 请求
     * @param token 模拟的 token，格式为 {@link SecurityProperties#getMockSecret()} + 用户编号
     * @param userType 用户类型
     * @return 模拟的 LoginUser
     */
    private LoginUser mockLoginUser(HttpServletRequest request, String token, Integer userType) {
        boolean explicitLocalOptIn = Boolean.TRUE.equals(
                environment.getProperty("YUDAO_LOCAL_MOCK_LOGIN_OPT_IN", Boolean.class, false));
        if (!allowsMockLogin(securityProperties, environment.getActiveProfiles(), explicitLocalOptIn)) {
            return null;
        }
        // 必须以 mockSecret 开头
        if (!token.startsWith(securityProperties.getMockSecret())) {
            return null;
        }
        // 构建模拟用户
        Long userId = Long.valueOf(token.substring(securityProperties.getMockSecret().length()));
        return new LoginUser().setId(userId).setUserType(userType)
                .setTenantId(WebFrameworkUtils.getTenantId(request));
    }

    static boolean allowsMockLogin(SecurityProperties properties, String[] profiles, boolean explicitLocalOptIn) {
        // 兼容已有的本地配置；即使历史 YAML 开启 mock，也必须明确二次启用。
        if (!explicitLocalOptIn || !Boolean.TRUE.equals(properties.getMockEnable())
                || profiles.length != 1 || !"local".equals(profiles[0])) {
            return false;
        }
        String secret = properties.getMockSecret();
        return secret != null && secret.matches("[A-Za-z0-9_-]{32,128}");
    }

}
