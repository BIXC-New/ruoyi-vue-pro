package cn.iocoder.yudao.module.promotion.service.storefront;

import jakarta.servlet.http.HttpServletRequest;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
public class MallStorefrontWebConfiguration implements WebMvcConfigurer {
    private final MallStorefrontService storefront;

    public MallStorefrontWebConfiguration(MallStorefrontService storefront) {
        this.storefront = storefront;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                String appKey = request.getHeader("X-Mall-App");
                if (appKey == null) return true;
                response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
                cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext.bind(request, storefront.validateAppContext(appKey));
                String path = request.getServletPath();
                if (path.endsWith("/promotion/diy-template/get") || path.endsWith("/promotion/diy-template/used")
                        || path.endsWith("/promotion/diy-page/get")) throw exception(FORBIDDEN);
                return true;
            }
        }).addPathPatterns("/app-api/**")
                .excludePathPatterns("/app-api/promotion/mall-storefront/bootstrap",
                        "/app-api/promotion/mall-storefront/page");
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                // Don't cache locale, lifecycle state, or published content in a shared proxy.
                response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                return true;
            }
        }).addPathPatterns("/app-api/promotion/mall-storefront/bootstrap",
                "/app-api/promotion/mall-storefront/page");
    }
}
