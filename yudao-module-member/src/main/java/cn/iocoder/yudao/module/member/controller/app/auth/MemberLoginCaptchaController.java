package cn.iocoder.yudao.module.member.controller.app.auth;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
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

@Tag(name = "用户端 - 会员登录人机验证", description = "提供会员密码登录所需的人机验证。")
@RestController
@RequestMapping("/member/auth/login-captcha")
@RequiredArgsConstructor
public class MemberLoginCaptchaController {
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

    @PostMapping("/get")
    @Operation(summary = "获取登录人机验证挑战", description = "仅限未登录请求。返回会员密码登录所需的人机挑战，不执行账号认证。")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public ResponseModel get(@RequestBody CaptchaVO input, HttpServletRequest request) {
        LoginChallengePolicy.requireGuest();
        return captcha.get(Audience.MEMBER, input, request);
    }

    @PostMapping("/check")
    @Operation(summary = "校验登录人机验证", description = "仅限未登录请求。提交挑战的校验结果。人机验证通过不代表会员身份认证成功。")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public ResponseModel check(@RequestBody CaptchaVO input, HttpServletRequest request) {
        LoginChallengePolicy.requireGuest();
        return captcha.check(Audience.MEMBER, input, request);
    }
}
