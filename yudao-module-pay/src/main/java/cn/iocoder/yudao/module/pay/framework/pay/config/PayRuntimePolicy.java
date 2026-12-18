package cn.iocoder.yudao.module.pay.framework.pay.config;

import cn.iocoder.yudao.module.pay.enums.notify.PayNotifyTypeEnum;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.pay.enums.ErrorCodeConstants.APP_CALLBACK_NOT_APPROVED;

/** Deployment-owned payment controls. Tenant admins cannot widen these rules. */
@Component
public final class PayRuntimePolicy {
    private static final Map<PayNotifyTypeEnum, Set<String>> DEV_PATHS = Map.of(
            PayNotifyTypeEnum.ORDER, Set.of("/app-api/trade/order/update-paid", "/admin-api/pay/wallet-recharge/update-paid", "/admin-api/pay/demo-order/update-paid"),
            PayNotifyTypeEnum.REFUND, Set.of("/admin-api/trade/after-sale/update-refunded", "/admin-api/pay/wallet-recharge/update-refunded", "/admin-api/pay/demo-order/update-refunded"),
            PayNotifyTypeEnum.TRANSFER, Set.of("/admin-api/trade/brokerage-withdraw/update-transferred", "/admin-api/pay/demo-withdraw/update-transferred"));
    private final boolean development;
    private final boolean mockEnabled;
    private final Set<String> approved = new HashSet<>();

    public PayRuntimePolicy(Environment environment,
            @Value("${yudao.pay.mock-enabled:${MX_PAY_MOCK_ENABLED:false}}") boolean requested,
            @Value("${yudao.pay.business-notify-allowlist:${MX_PAY_BUSINESS_NOTIFY_ALLOWLIST:}}") String allowlist) {
        String[] profiles = environment.getActiveProfiles();
        development = profiles.length != 0 && Arrays.stream(profiles).allMatch(p -> p.equals("dev") || p.equals("local"));
        mockEnabled = requested && development;
        if (!allowlist.isBlank()) {
            for (String raw : allowlist.split(",", -1)) {
                String rule = raw.trim();
                int split = rule.indexOf('=');
                if (split <= 0 || !rule.substring(0, split).matches("[0-9]+/[A-Za-z0-9_.-]+/(order|refund|transfer)")
                        || !httpsEndpoint(rule.substring(split + 1))) {
                    throw new IllegalArgumentException("支付业务回调白名单配置不合法");
                }
                approved.add(rule);
            }
        }
    }

    public boolean mockAllowed() {
        return mockEnabled;
    }

    public void requireDestination(Long tenant, String appKey, PayNotifyTypeEnum type, String url) {
        if (type == null || url == null) {
            throw exception(APP_CALLBACK_NOT_APPROVED);
        }
        if (development && DEV_PATHS.get(type).stream().anyMatch(path -> url.equals("http://127.0.0.1:48080" + path))) {
            return;
        }
        if (tenant != null && appKey != null && httpsEndpoint(url)
                && approved.contains(tenant + "/" + appKey + "/" + type.name().toLowerCase(java.util.Locale.ROOT) + "=" + url)) {
            return;
        }
        throw exception(APP_CALLBACK_NOT_APPROVED);
    }

    private static boolean httpsEndpoint(String text) {
        try {
            URI uri = URI.create(text);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getRawUserInfo() == null
                    && uri.getRawQuery() == null && uri.getRawFragment() == null && !uri.getRawPath().isEmpty()
                    && uri.getRawPath().matches("/[A-Za-z0-9_./~-]*") && uri.normalize().equals(uri);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
