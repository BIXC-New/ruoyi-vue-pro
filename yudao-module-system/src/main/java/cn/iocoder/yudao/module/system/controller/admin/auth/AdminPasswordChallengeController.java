package cn.iocoder.yudao.module.system.controller.admin.auth;

import io.swagger.v3.oas.annotations.tags.Tag;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.system.framework.password.PasswordEnvelope;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "管理后台 - 口令保护挑战", description = "管理端需保护口令的操作发起临时挑战，不直接完成身份认证。")
@RestController
public class AdminPasswordChallengeController {
    private final PasswordEnvelope envelope;

    public AdminPasswordChallengeController(PasswordEnvelope envelope) {
        this.envelope = envelope;
    }

    @PostMapping("/system/auth/password-challenge")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "获取单次口令挑战", description = "为支持口令保护的管理端操作申请短时挑战；响应指示当前操作是否要求额外加密，不用于认证登录。")
    public CommonResult<PasswordEnvelope.Challenge> challenge(@RequestBody @Valid PasswordEnvelope.Request body,
                                                             HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return CommonResult.success(envelope.issue(true, body, request.getRemoteAddr()));
    }
}
