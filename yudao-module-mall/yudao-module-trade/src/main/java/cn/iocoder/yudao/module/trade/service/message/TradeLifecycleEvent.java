package cn.iocoder.yudao.module.trade.service.message;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;

public record TradeLifecycleEvent(Type type, Long tenantId, Long orderId, String orderNo,
                                  Long afterSaleId, Long memberId, Long incidentId) {

    public static TradeLifecycleEvent order(Type type, TradeOrderDO order) {
        return new TradeLifecycleEvent(type, TenantContextHolder.getTenantId(), order.getId(), order.getNo(),
                null, order.getUserId(), null);
    }

    public static TradeLifecycleEvent sale(Type type, AfterSaleDO sale) {
        return new TradeLifecycleEvent(type, TenantContextHolder.getTenantId(), sale.getOrderId(), sale.getOrderNo(),
                sale.getId(), sale.getUserId(), null);
    }

    public Long subjectId() {
        return incidentId != null ? incidentId : afterSaleId != null ? afterSaleId : orderId;
    }

    public enum Type {
        ORDER_CREATED, ORDER_PAID, ORDER_SHIPPED, AFTER_SALE_CREATED, AFTER_SALE_WAIT_REFUND, AFTER_SALE_REFUNDED, AUTO_DELIVERY_FAILED;

        public boolean forAdmin() {
            return this == ORDER_PAID || this == AFTER_SALE_CREATED || this == AFTER_SALE_WAIT_REFUND
                    || this == AUTO_DELIVERY_FAILED;
        }
    }
}
