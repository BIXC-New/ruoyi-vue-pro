package cn.iocoder.yudao.module.member.framework.age;

import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.module.member.service.age.MemberAgeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Set;

/**
 * 与 Web 自动配置相同的包匹配规则。仅按 Spring 已解析的目标方法放行，
 * 不依赖 URL 字符串、客户端声称的年龄或 @PermitAll。
 */
@Configuration(proxyBeanMethods = false)
public class MemberAgeGuard implements WebMvcConfigurer, HandlerInterceptor {

    private static final String MODULE = "cn.iocoder.yudao.module.";
    private static final Set<String> EXEMPT = Set.of(
            "member.controller.app.auth.AppAuthController#register",
            "member.controller.app.auth.AppAuthController#login",
            "member.controller.app.auth.AppAuthController#logout",
            "member.controller.app.auth.AppAuthController#refreshToken",
            "member.controller.app.auth.AppAuthController#smsLogin",
            "member.controller.app.auth.AppAuthController#sendSmsCode",
            "member.controller.app.auth.AppAuthController#validateSmsCode",
            "member.controller.app.auth.AppAuthController#socialAuthRedirect",
            "member.controller.app.auth.AppAuthController#socialLogin",
            "member.controller.app.auth.AppAuthController#weixinMiniAppLogin",
            "member.controller.app.auth.AppAuthController#createWeixinMpJsapiSignature",
            "member.controller.app.auth.AppPasswordChallengeController#challenge",
            // 小程序冷启动需要预载公开的订阅模板元数据，不涉及会员或订单资料。
            "member.controller.app.social.AppSocialUserController#getSubscribeTemplateList",
            "member.controller.app.user.AppMemberUserController#resetUserPassword",
            "member.controller.app.user.AppMemberAgeController#policy",
            "member.controller.app.user.AppMemberAgeController#status",
            "member.controller.app.user.AppMemberAgeController#complete",
            "system.controller.app.tenant.AppTenantController#getTenantByWebsite",
            "trade.controller.app.config.AppTradeConfigController#getMallLanguage",
            "promotion.controller.app.diy.AppDiyTemplateController#getUsedDiyTemplate",
            "promotion.controller.app.diy.AppDiyTemplateController#getDiyTemplate",
            "promotion.controller.app.diy.AppDiyPageController#getDiyPage",
            // 由支付模块异步通知，业务端仍负责核对支付流水。
            "trade.controller.app.order.AppTradeOrderController#updateOrderPaid");

    private final AntPathMatcher packages = new AntPathMatcher(".");
    private final WebProperties properties;
    private final MemberAgeService service;

    public MemberAgeGuard(WebProperties properties, @Lazy MemberAgeService service) {
        this.properties = properties;
        this.service = service;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).order(1000);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method
                && packages.match(properties.getAppApi().getController(), method.getBeanType().getPackageName())
                && !exempt(method.getBeanType().getName(), method.getMethod().getName(), request)) {
            service.requireVerified();
        }
        return true;
    }

    static boolean exempt(String type, String method, HttpServletRequest request) {
        if (!type.startsWith(MODULE)) {
            return false;
        }
        String target = type.substring(MODULE.length()) + "#" + method;
        if ("promotion.controller.app.article.AppArticleController#getArticle".equals(target)) {
            String[] titles = request.getParameterValues("title");
            return request.getParameterValues("id") == null && request.getParameterValues("id[]") == null
                    && titles != null && titles.length == 1
                    && ("用户协议".equals(titles[0]) || "隐私协议".equals(titles[0]));
        }
        return EXEMPT.contains(target);
    }
}
