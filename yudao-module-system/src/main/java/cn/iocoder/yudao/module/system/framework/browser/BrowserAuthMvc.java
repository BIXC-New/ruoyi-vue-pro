package cn.iocoder.yudao.module.system.framework.browser;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.system.controller.admin.auth.AuthController;
import cn.iocoder.yudao.module.system.controller.admin.auth.vo.AuthQrcodePollRespVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.*;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.Set;

@ControllerAdvice
public class BrowserAuthMvc implements WebMvcConfigurer, HandlerInterceptor, ResponseBodyAdvice<Object> {

    private static final String MEMBER_AUTH = "cn.iocoder.yudao.module.member.controller.app.auth.AppAuthController";
    private static final Set<String> ADMIN = Set.of("login", "smsLogin", "socialQuickLogin", "qrcodeLogin", "refreshToken", "logout");
    private static final Set<String> MEMBER = Set.of("register", "login", "smsLogin", "socialLogin", "weixinMiniAppLogin",
            "refreshToken", "logout");
    private final BrowserAuthPolicy policy;

    public BrowserAuthMvc(@Lazy BrowserAuthPolicy policy) {
        this.policy = policy;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).order(900);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method) {
            var type = method.getBeanType();
            var operation = method.getMethod().getName();
            if (AuthController.class.isAssignableFrom(type) && ADMIN.contains(operation)) {
                policy.authorize(request, true);
            } else if (MEMBER_AUTH.equals(type.getName()) && MEMBER.contains(operation)) {
                policy.authorize(request, false);
            }
        }
        return true;
    }

    @Override
    public boolean supports(MethodParameter type, Class<? extends HttpMessageConverter<?>> converter) {
        return CommonResult.class.isAssignableFrom(type.getParameterType());
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter type, MediaType contentType,
                                  Class<? extends HttpMessageConverter<?>> converter,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        if (body instanceof CommonResult<?> result && result.isSuccess()
                && request instanceof ServletServerHttpRequest rq && response instanceof ServletServerHttpResponse rs
                && BrowserAuthPolicy.state(rq.getServletRequest()) != null) {
            Object data = result.getData();
            if (data instanceof AuthQrcodePollRespVO qr) {
                data = qr.getLogin();
            }
            if (data instanceof BrowserRefreshToken login) {
                policy.issue(rq.getServletRequest(), rs.getServletResponse(), login);
            }
        }
        return body;
    }
}
