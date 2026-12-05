package cn.iocoder.yudao.module.trade.job.order;

import cn.iocoder.yudao.framework.tenant.core.job.TenantJob;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryAutoService;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryService;
import jakarta.annotation.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 处理待发货订单、同步平台揽收状态和发送运营通知。
 */
@Component
public class TradeOrderAutoDeliveryJob {

    @Resource
    private DeliveryAutoService autoService;

    @Resource
    private LocalDeliveryService localDeliveryService;

    @Scheduled(fixedDelay = 60_000L)
    @TenantJob
    public String execute() {
        try {
            return autoService.processPending();
        } finally {
            localDeliveryService.processPending();
        }
    }

}
