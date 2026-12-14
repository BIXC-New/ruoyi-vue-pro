package cn.iocoder.yudao.module.trade.service.order.handler;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuUpdateStockReqDTO;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuUpdateStockReqDTO.EventType;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleWayEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSalePolicy;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;
import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.AFTER_SALE_NOT_FOUND;
import static java.util.Collections.singletonList;

/**
 * 商品 SKU 库存的 {@link TradeOrderHandler} 实现类
 *
 * @author 芋道源码
 */
@Component
public class TradeProductSkuOrderHandler implements TradeOrderHandler {

    @Resource
    private ProductSkuApi productSkuApi;

    @Resource
    private AfterSaleMapper afterSaleMapper;

    @Override
    public void afterOrderPersist(TradeOrderDO order, List<TradeOrderItemDO> orderItems) {
        productSkuApi.updateSkuStock(stockRequest(order, orderItems, EventType.ORDER_DEDUCT));
    }

    @Override
    public void afterCancelOrder(TradeOrderDO order, List<TradeOrderItemDO> orderItems) {
        // 售后的订单项，已经在 afterCancelOrderItem 回滚库存，所以这里不需要重复回滚
        orderItems = filterOrderItemListByNoneAfterSale(orderItems);
        if (CollUtil.isEmpty(orderItems)) {
            return;
        }
        productSkuApi.updateSkuStock(stockRequest(order, orderItems, EventType.ORDER_CANCEL_RESTORE));
    }

    @Override
    public void afterCancelOrderItem(TradeOrderDO order, TradeOrderItemDO orderItem) {
        AfterSaleDO afterSale = orderItem.getAfterSaleId() == null ? null
                : afterSaleMapper.selectById(orderItem.getAfterSaleId());
        if (afterSale == null || !order.getId().equals(afterSale.getOrderId())
                || !orderItem.getId().equals(afterSale.getOrderItemId()) || afterSale.getWay() == null) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        // 当前所有配送方式都扣本店 SKU。未来接入代发时必须按订单行货源快照隔离，不能用配送方式推断。
        int count = AfterSalePolicy.restoreCount(orderItem.getCount(),
                TradeOrderStatusEnum.isUndelivered(order.getStatus()),
                AfterSaleWayEnum.RETURN_AND_REFUND.getWay().equals(afterSale.getWay()),
                afterSale.getQualifiedCount());
        if (count == 0) {
            return;
        }
        ProductSkuUpdateStockReqDTO request = stockRequest(order, singletonList(orderItem), EventType.AFTER_SALE_RESTORE)
                .setAfterSaleId(afterSale.getId()).setAfterSaleNo(afterSale.getNo()).setAfterSaleWay(afterSale.getWay());
        request.getItems().get(0).setIncrCount(count);
        productSkuApi.updateSkuStock(request);
    }

    private ProductSkuUpdateStockReqDTO stockRequest(TradeOrderDO order, List<TradeOrderItemDO> items, EventType type) {
        int direction = type == EventType.ORDER_DEDUCT ? -1 : 1;
        return new ProductSkuUpdateStockReqDTO(items.stream()
                .map(item -> new ProductSkuUpdateStockReqDTO.Item().setId(item.getSkuId())
                        .setOrderItemId(item.getId()).setIncrCount(direction * item.getCount()))
                .toList()).setEventType(type).setOrderId(order.getId()).setOrderNo(order.getNo());
    }

}
