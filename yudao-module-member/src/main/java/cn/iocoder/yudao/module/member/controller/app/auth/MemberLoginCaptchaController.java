package cn.iocoder.yudao.module.member.controller.app.auth;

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
@RequestMapping("/member/auth/login-captcha")
@RequiredArgsConstructor
public class MemberLoginCaptchaController {
    private final PasswordLoginCaptcha captcha;

    @PostMapping("/get")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public ResponseModel get(@RequestBody CaptchaVO input, HttpServletRequest request) {
        return captcha.get(Audience.MEMBER, input, request);
    }

    @PostMapping("/check")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public ResponseModel check(@RequestBody CaptchaVO input, HttpServletRequest request) {
        return captcha.check(Audience.MEMBER, input, request);
    }
}
