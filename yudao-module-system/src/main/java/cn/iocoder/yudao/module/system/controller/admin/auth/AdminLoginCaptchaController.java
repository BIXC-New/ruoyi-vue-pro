package cn.iocoder.yudao.module.system.controller.admin.auth;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.system.framework.captcha.core.PasswordLoginCaptcha;
import cn.iocoder.yudao.module.system.framework.captcha.core.PasswordLoginCaptcha.Audience;
import com.anji.captcha.model.common.ResponseModel;
import com.anji.captcha.model.vo.CaptchaVO;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/system/auth/login-captcha")
@RequiredArgsConstructor
public class AdminLoginCaptchaController {
    private final PasswordLoginCaptcha captcha;

    @PostMapping("/get")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public ResponseModel get(@RequestBody CaptchaVO input, HttpServletRequest request) {
        return captcha.get(Audience.ADMIN, input, request);
    }

    @PostMapping("/check")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public ResponseModel check(@RequestBody CaptchaVO input, HttpServletRequest request) {
        return captcha.check(Audience.ADMIN, input, request);
    }
}
