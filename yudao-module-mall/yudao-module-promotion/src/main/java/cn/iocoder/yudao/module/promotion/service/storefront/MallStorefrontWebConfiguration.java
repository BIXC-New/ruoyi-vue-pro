package cn.iocoder.yudao.module.promotion.service.storefront;

import cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

@Configuration(proxyBeanMethods = false)
public class MallStorefrontWebConfiguration implements WebMvcConfigurer {

    private static final String BOOTSTRAP_PATH = "/app-api/promotion/mall-storefront/bootstrap";
    private static final String PUBLIC_PAGE_PATH = "/app-api/promotion/mall-storefront/page";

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
                if (appKey == null) {
                    return true;
                }
                response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
                MallPaymentAppContext.bind(request, storefront.validateAppContext(appKey));
                String path = request.getServletPath();
                if (path.endsWith("/promotion/diy-template/get") || path.endsWith("/promotion/diy-template/used")
                        || path.endsWith("/promotion/diy-page/get")) {
                    throw exception(FORBIDDEN);
                }
                return true;
            }
        }).addPathPatterns("/app-api/**")
                .excludePathPatterns(BOOTSTRAP_PATH, PUBLIC_PAGE_PATH);
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                // 装修内容、语言及发布状态按当前应用返回，不允许共享缓存。
                response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                return true;
            }
        }).addPathPatterns(BOOTSTRAP_PATH, PUBLIC_PAGE_PATH);
    }

}
