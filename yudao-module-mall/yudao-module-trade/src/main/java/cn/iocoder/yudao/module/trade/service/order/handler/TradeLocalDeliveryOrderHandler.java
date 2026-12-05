package cn.iocoder.yudao.module.trade.service.order.handler;

import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryService.FulfillmentChanged;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class TradeLocalDeliveryOrderHandler implements TradeOrderHandler {

    private final ApplicationEventPublisher eventPublisher;

    @Override
    public void afterOrderCreate(TradeOrderDO order, List<TradeOrderItemDO> orderItems) {
        if (Boolean.TRUE.equals(order.getPayStatus())) {
            publish(order, false);
        }
    }

    @Override
    public void afterPayOrder(TradeOrderDO order, List<TradeOrderItemDO> orderItems) {
        publish(order, false);
    }

    @Override
    public void afterCancelOrder(TradeOrderDO order, List<TradeOrderItemDO> orderItems) {
        publish(order, true);
    }

    private void publish(TradeOrderDO order, boolean cancelled) {
        if (DeliveryTypeEnum.isLocal(order.getDeliveryType())) {
            eventPublisher.publishEvent(FulfillmentChanged.from(order.getId(), cancelled));
        }
    }

}
