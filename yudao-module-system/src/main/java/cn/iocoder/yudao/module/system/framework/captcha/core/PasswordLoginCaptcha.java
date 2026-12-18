package cn.iocoder.yudao.module.system.framework.captcha.core;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.controller.admin.captcha.CaptchaController;
import com.anji.captcha.model.common.ResponseModel;
import com.anji.captcha.model.vo.CaptchaVO;
import com.anji.captcha.service.CaptchaService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.system.enums.ErrorCodeConstants.AUTH_LOGIN_CAPTCHA_CODE_ERROR;

@Service
public class PasswordLoginCaptcha {

    public enum Audience { ADMIN, MEMBER }
    private static final Duration PUZZLE_TTL = Duration.ofMinutes(2);
    private static final Duration TICKET_TTL = Duration.ofMinutes(2);
    private static final String INVALID = "请重新完成验证码";

    private final CaptchaService captchaService;
    private final StringRedisTemplate redis;
    private final boolean tenantEnabled;
    private final boolean required;

    public PasswordLoginCaptcha(CaptchaService captchaService, StringRedisTemplate redis,
                                @Value("${yudao.tenant.enable:true}") boolean tenantEnabled,
                                Environment environment) {
        this.captchaService = captchaService;
        this.redis = redis;
        this.tenantEnabled = tenantEnabled;
        String[] profiles = environment.getActiveProfiles();
        // 只有服务端明确的单一 local 环境允许关闭图片校验，配置缺失或不明时保持开启。
        this.required = !(profiles.length == 1 && "local".equals(profiles[0])
                && "false".equalsIgnoreCase(environment.getProperty("yudao.captcha.enable", "true").trim()));
    }

    public boolean isRequired() {
        return required;
    }

    public ResponseModel get(Audience scope, CaptchaVO payload, HttpServletRequest request) {
        String prefix = prefix(scope);
        if (!required || !supported(payload.getCaptchaType())) {
            return failed();
        }
        CaptchaVO input = new CaptchaVO();
        input.setCaptchaType(payload.getCaptchaType());
        input.setBrowserInfo(CaptchaController.getRemoteId(request));
        ResponseModel result = captchaService.get(input);
        if (result == null || !result.isSuccess() || !(result.getRepData() instanceof CaptchaVO puzzle)
                || !captchaToken(puzzle.getToken())) {
            return failed();
        }
        redis.opsForValue().set(prefix + "p:" + puzzle.getToken(), input.getCaptchaType(), PUZZLE_TTL);
        return result;
    }

    public ResponseModel check(Audience scope, CaptchaVO payload, HttpServletRequest request) {
        String prefix = prefix(scope);
        if (!required || !supported(payload.getCaptchaType()) || !captchaToken(payload.getToken())
                || payload.getPointJson() == null || payload.getPointJson().isBlank() || payload.getPointJson().length() > 2048) {
            return failed();
        }
        String type = redis.opsForValue().getAndDelete(prefix + "p:" + payload.getToken());
        if (!payload.getCaptchaType().equals(type)) {
            return failed();
        }
        CaptchaVO input = new CaptchaVO();
        input.setCaptchaType(type);
        input.setToken(payload.getToken());
        input.setPointJson(payload.getPointJson());
        input.setBrowserInfo(CaptchaController.getRemoteId(request));
        ResponseModel result = captchaService.check(input);
        if (result == null || !result.isSuccess()) {
            return failed();
        }
        String ticket = UUID.randomUUID().toString().replace("-", "");
        redis.opsForValue().set(prefix + "t:" + ticket, "1", TICKET_TTL);
        return ResponseModel.successData(Map.of("captchaVerification", ticket));
    }

    public void require(Audience scope, String ticket) {
        String prefix = prefix(scope);
        if (!required) {
            return;
        }
        if (ticket == null || !ticket.matches("[0-9a-f]{32}")
                || !"1".equals(redis.opsForValue().getAndDelete(prefix + "t:" + ticket))) {
            throw exception(AUTH_LOGIN_CAPTCHA_CODE_ERROR, INVALID);
        }
    }

    private String prefix(Audience scope) {
        if (!tenantEnabled) {
            return "password-login-captcha:v1:" + scope.name() + ":single:";
        }
        Long tenant = TenantContextHolder.getTenantId();
        if (tenant == null || TenantContextHolder.isIgnore()) {
            throw exception(AUTH_LOGIN_CAPTCHA_CODE_ERROR, INVALID);
        }
        return "password-login-captcha:v1:" + scope.name() + ":" + tenant + ":";
    }

    private static boolean supported(String type) {
        return "blockPuzzle".equals(type) || "clickWord".equals(type);
    }

    private static boolean captchaToken(String token) {
        return token != null && token.matches("[A-Za-z0-9_-]{1,128}");
    }

    private static ResponseModel failed() {
        return ResponseModel.errorMsg(INVALID);
    }
}
