package cn.iocoder.yudao.module.member.framework.age;

import cn.iocoder.yudao.module.member.service.age.MemberAgeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.lang.annotation.*;

/** 只保护实际结算和下单，不影响普通浏览、注册、购物车及支付回调。 */
@Configuration(proxyBeanMethods = false)
public class MemberAgeGuard implements WebMvcConfigurer, HandlerInterceptor {
    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Purchase {}

    private final MemberAgeService service;

    public MemberAgeGuard(@Lazy MemberAgeService service) {
        this.service = service;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).order(1000);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method && method.hasMethodAnnotation(Purchase.class)) {
            service.requireVerified();
        }
        return true;
    }
}
