package cn.iocoder.yudao.module.member.service.address;

import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaSource;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;

@Data
@Component
@ConfigurationProperties("yudao.member.address-suggestions")
public class AddressSuggestionProperties implements PaidQuotaSource {
    private boolean enabled;
    private String endpoint;
    private List<String> allowedHosts = List.of();
    @lombok.ToString.Exclude
    private Map<Long, String> tenantKeys = Map.of();
    private int timeoutMs = 1500;
    private int memberPerMinute = 12;
    private int tenantPerMinute = 180;
    private int memberPerDay = 120;
    private int tenantPerDay = 2000;
    private int globalPerDay = 10000;

    @Override
    public java.util.List<Rule> quotaRules() {
        return java.util.List.of(new Rule("address", "地址联想", tenantPerDay));
    }
}
