package cn.iocoder.yudao.module.system.framework.paid;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 按 MVC 已匹配的处理方法判定策略，无需匹配原始 URI 或解析请求体。 */
@Component
@RequiredArgsConstructor
public class PaidApiInterceptor implements WebMvcConfigurer, HandlerInterceptor {
    private final PaidApiGuard guard;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method && !"OPTIONS".equals(request.getMethod())) {
            PaidApi api = method.getMethodAnnotation(PaidApi.class);
            if (api != null) {
                guard.requireRequest(request, api.value());
            }
        }
        return true;
    }
}
