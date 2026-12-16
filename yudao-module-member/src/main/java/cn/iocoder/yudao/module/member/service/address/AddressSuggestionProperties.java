package cn.iocoder.yudao.module.member.service.address;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;

@Data
@Component
@ConfigurationProperties("yudao.member.address-suggestions")
public class AddressSuggestionProperties {
    private boolean enabled;
    private String endpoint;
    private List<String> allowedHosts = List.of();
    @lombok.ToString.Exclude
    private Map<Long, String> tenantKeys = Map.of();
    private int timeoutMs = 1500;
    private int memberPerMinute = 12;
    private int tenantPerMinute = 180;
}
