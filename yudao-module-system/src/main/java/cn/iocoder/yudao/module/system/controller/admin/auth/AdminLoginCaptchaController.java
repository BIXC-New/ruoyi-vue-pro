package cn.iocoder.yudao.module.system.controller.admin.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.system.framework.captcha.core.LoginChallengePolicy;
import cn.iocoder.yudao.module.system.framework.captcha.core.PasswordLoginCaptcha;
import cn.iocoder.yudao.module.system.framework.captcha.core.PasswordLoginCaptcha.Audience;
import com.anji.captcha.model.common.ResponseModel;
import com.anji.captcha.model.vo.CaptchaVO;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.tenant.core.aop.TenantIgnore;
import org.springframework.http.HttpHeaders;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "管理后台 - 密码登录人机校验", description = "管理端密码登录专用的人机挑战申请和作答，验证通过后获得一次性登录凭证。")
@RestController
@RequestMapping("/system/auth/login-captcha")
@RequiredArgsConstructor
public class AdminLoginCaptchaController {
    private final PasswordLoginCaptcha captcha;

    @GetMapping("/policy")
    @Operation(summary = "查询图片验证码策略", description = "返回服务端生效的图片验证要求。true 表示应展示并完成验证码，false 仅用于明确关闭验证的本地环境。本接口不发送图片或签发凭证。")
    @PermitAll
    @TenantIgnore
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<Boolean> policy(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return CommonResult.success(captcha.isRequired());
    }

    @Operation(summary = "获取管理端密码登录人机挑战", description = "仅限未登录请求。为管理端密码登录申请一个人机校验图形挑战，同一挑战不能跨租户或跨商城端使用。")
    @PostMapping("/get")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public ResponseModel get(@RequestBody CaptchaVO input, HttpServletRequest request) {
        LoginChallengePolicy.requireGuest();
        return captcha.get(Audience.ADMIN, input, request);
    }

    @Operation(summary = "校验管理端密码登录人机挑战", description = "仅限未登录请求。提交管理端人机挑战的作答；通过后返回一次性短时凭证，需随账号密码登录请求提交。")
    @PostMapping("/check")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public ResponseModel check(@RequestBody CaptchaVO input, HttpServletRequest request) {
        LoginChallengePolicy.requireGuest();
        return captcha.check(Audience.ADMIN, input, request);
    }
}
