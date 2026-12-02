package cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto;

import java.math.BigDecimal;
import java.util.List;

public record DeliveryAutoConfigRespVO(Long id, String provider, boolean enabled, Integer priority,
                                       String senderName, String senderMobile,
                                       String senderAddress, String callbackUrl, Long notifyUserId,
                                       BigDecimal fallbackWeight, List<Long> expressIds,
                                       boolean apiKeyConfigured, boolean apiSecretConfigured,
                                       boolean customerConfigured) {
}
