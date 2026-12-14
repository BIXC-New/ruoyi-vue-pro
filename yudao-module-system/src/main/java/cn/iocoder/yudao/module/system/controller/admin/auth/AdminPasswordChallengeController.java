package cn.iocoder.yudao.module.system.controller.admin.auth;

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

@RestController
public class AdminPasswordChallengeController {
    private final PasswordEnvelope envelope;

    public AdminPasswordChallengeController(PasswordEnvelope envelope) {
        this.envelope = envelope;
    }

    @PostMapping("/system/auth/password-challenge")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "获取单次口令挑战")
    public CommonResult<PasswordEnvelope.Challenge> challenge(@RequestBody @Valid PasswordEnvelope.Request body,
                                                             HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return CommonResult.success(envelope.issue(true, body, request.getRemoteAddr()));
    }
}
