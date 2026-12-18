package cn.iocoder.yudao.module.trade.service.order.handler;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleWayEnum;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class TradeProductSkuOrderHandlerTest extends BaseMockitoUnitTest {

    @InjectMocks
    private TradeProductSkuOrderHandler handler;
    @Mock
    private ProductSkuApi sku;
    @Mock
    private AfterSaleMapper sales;

    @Test
    void refundsBeforeHandoverReleaseLocalStockForEveryDeliveryMode() {
        TradeOrderDO order = new TradeOrderDO().setId(1L).setStatus(TradeOrderStatusEnum.UNDELIVERED.getStatus());
        TradeOrderItemDO item = new TradeOrderItemDO().setId(2L).setCount(3).setSkuId(4L).setAfterSaleId(5L);
        when(sales.selectById(5L)).thenReturn(new AfterSaleDO().setId(5L).setOrderId(1L)
                .setOrderItemId(2L).setWay(AfterSaleWayEnum.REFUND.getWay()));
        for (DeliveryTypeEnum mode : DeliveryTypeEnum.values()) {
            handler.afterCancelOrderItem(order.setDeliveryType(mode.getType()), item);
        }
        verify(sku, times(DeliveryTypeEnum.values().length))
                .updateSkuStock(argThat(req -> req.getItems().get(0).getIncrCount() == 3));
    }

    @Test
    void missingReferenceNeverRestocks() {
        assertThrows(ServiceException.class,
                () -> handler.afterCancelOrderItem(new TradeOrderDO(), new TradeOrderItemDO()));
        verifyNoInteractions(sku);
    }
}
