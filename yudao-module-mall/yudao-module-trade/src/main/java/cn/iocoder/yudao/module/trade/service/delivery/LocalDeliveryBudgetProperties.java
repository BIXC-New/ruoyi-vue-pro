package cn.iocoder.yudao.module.trade.service.delivery;

import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaSource;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties("yudao.trade.local-delivery-budget")
public class LocalDeliveryBudgetProperties implements PaidQuotaSource {
    private int memberPerMinute = 24;
    private int tenantPerMinute = 180;
    private int memberPerDay = 180;
    private int tenantPerDay = 2000;
    private int globalPerDay = 10000;

    @Override
    public java.util.List<Rule> quotaRules() {
        return java.util.List.of(new Rule("delivery", "同城配送", tenantPerDay));
    }
}
