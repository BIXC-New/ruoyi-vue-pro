package cn.iocoder.yudao.module.system.framework.paid;

import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaSource;

import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** 入口次数和实际计费尝试分开计数。所有数值应按供应商套餐、租户规模和历史峰值调整。 */
@Component
@ConfigurationProperties("yudao.paid-api")
@Validated
@Getter
@Setter
public class PaidApiProperties implements PaidQuotaSource {
    private boolean auxiliaryIpEnabled = true;
    @Min(1)
    private int smsUserHour = 10;
    @Min(1)
    private int smsIpMinute = 6;
    @Min(1)
    private int trackingIpMinute = 60;
    @Min(1)
    private int smsTenantDay = 500;
    @Min(1)
    private int smsGlobalDay = 2000;
    @Min(1)
    private int smsRecipientDay = 30;
    @Min(1)
    private int trackingUserHour = 30;
    @Min(1)
    private int trackingWaybillHour = 4;
    @Min(1)
    private int trackingTenantDay = 2000;
    @Min(1)
    private int trackingGlobalDay = 10000;

    @Override
    public java.util.List<Rule> quotaRules() {
        return java.util.List.of(new Rule("sms", "短信发送", smsTenantDay), new Rule("tracking", "物流查询", trackingTenantDay));
    }
}
