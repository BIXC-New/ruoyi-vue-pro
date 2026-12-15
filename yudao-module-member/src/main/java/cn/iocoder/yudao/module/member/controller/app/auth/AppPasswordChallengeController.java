package cn.iocoder.yudao.module.member.controller.app.auth;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.system.framework.password.PasswordEnvelope;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "用户端 - 会员口令挑战", description = "为受保护的会员口令操作提供一次性加密挑战。")
@RestController
public class AppPasswordChallengeController {
    private final PasswordEnvelope envelope;

    public AppPasswordChallengeController(PasswordEnvelope envelope) {
        this.envelope = envelope;
    }

    @PostMapping("/member/auth/password-challenge")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "获取单次口令挑战", description = "为对应的受保护口令操作申请短时、单次使用的挑战；该响应不代表登录成功。")
    public CommonResult<PasswordEnvelope.Challenge> challenge(@RequestBody @Valid PasswordEnvelope.Request body,
                                                             HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return CommonResult.success(envelope.issue(false, body, request.getRemoteAddr()));
    }
}
