package cn.iocoder.yudao.module.member.controller.app.auth;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;

@Tag(name="会员端通道授权", description="为本人的有效登录会话签发指定用途的短期票据，不签发普通 API 凭据。")
@RestController
@RequestMapping("/member/auth")
@RequiredArgsConstructor
public class AppChannelTicketController {
    private final ChannelTicketApi tickets;
    @PostMapping("/channel-ticket")
    @Operation(summary="申请当前会话的短期通道票据", description="实时连接票仅供一次握手。报表票仅限对应引擎，且仅管理员可申请。不返回访问或刷新凭据。")
    @ApiAccessLog(enable=false, requestEnable=false, responseEnable=false)
    public org.springframework.http.ResponseEntity<CommonResult<String>> issue(@RequestParam ChannelTicketApi.Audience audience) {
        var user = SecurityFrameworkUtils.getLoginUser();
        if (audience == null || audience.report() || user == null || !UserTypeEnum.MEMBER.getValue().equals(user.getUserType())
                || (user.getVisitTenantId() != null && !java.util.Objects.equals(user.getTenantId(),user.getVisitTenantId()))) {
            return org.springframework.http.ResponseEntity.status(403).cacheControl(org.springframework.http.CacheControl.noStore()).body(CommonResult.error(FORBIDDEN));
        }
        return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).body(CommonResult.success(tickets.issue(audience,user.getSessionId(),user.getTenantId(),user.getId(),user.getUserType())));
    }
}
