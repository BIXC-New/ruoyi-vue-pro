package cn.iocoder.yudao.module.system.controller.admin.auth;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.security.core.util.ReportChannelCookies;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;

@Tag(name="管理端通道授权", description="为本人的有效登录会话签发指定用途的短期票据，不签发普通 API 凭据。")
@RestController
@RequestMapping("/system/auth")
@RequiredArgsConstructor
public class AdminChannelTicketController {
    private final ChannelTicketApi tickets;
    private final org.springframework.core.env.Environment environment;
    @PostMapping("/channel-ticket")
    @Operation(summary="申请当前会话的短期通道票据", description="实时连接票仅供一次握手。报表票仅限对应引擎，且仅管理员可申请。不返回访问或刷新凭据。")
    @ApiAccessLog(enable=false, requestEnable=false, responseEnable=false)
    public ResponseEntity<CommonResult<String>> issue(@RequestParam ChannelTicketApi.Audience audience, HttpServletRequest request) {
        var user = SecurityFrameworkUtils.getLoginUser();
        if (user == null || !UserTypeEnum.ADMIN.getValue().equals(user.getUserType())
                || (user.getVisitTenantId() != null && !java.util.Objects.equals(user.getTenantId(),user.getVisitTenantId()))) {
            return ResponseEntity.status(403).cacheControl(CacheControl.noStore()).body(CommonResult.error(FORBIDDEN));
        }
        var out = ResponseEntity.ok().cacheControl(CacheControl.noStore());
        String ticket = tickets.issue(audience, user.getSessionId(), user.getTenantId(), user.getId(), user.getUserType());
        if (!audience.report()) {
            return out.body(CommonResult.success(ticket));
        }
        // BI SDK loads resources under both disjoint prefixes. Never widen the cookie to "/".
        java.util.List<String> paths = audience == ChannelTicketApi.Audience.BI ?
                java.util.List.of("/drag", "/jimubi") : java.util.List.of(ReportChannelCookies.path(audience));
        boolean local = java.util.Arrays.asList(environment.getActiveProfiles()).equals(java.util.List.of("local"));
        boolean secure = request.isSecure() || !local || !ReportChannelCookies.loopback(request.getServerName());
        for (String path : paths) {
            ResponseCookie cookie = ResponseCookie.from(ReportChannelCookies.name(audience), ticket)
                    .httpOnly(true).secure(secure).sameSite("Strict").path(request.getContextPath() + path)
                    .maxAge(Duration.ofMinutes(5)).build();
            out.header("Set-Cookie", cookie.toString());
        }
        // SDKs expect a token-shaped parameter; this is a public session row identifier, not a credential.
        return out.body(CommonResult.success("session." + user.getSessionId()));
    }
}
