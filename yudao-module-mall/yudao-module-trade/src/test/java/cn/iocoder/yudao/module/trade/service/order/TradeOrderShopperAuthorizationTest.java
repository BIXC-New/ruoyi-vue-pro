package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_NOT_FOUND;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeOrderShopperAuthorizationTest extends BaseMockitoUnitTest {

    @Mock private TradeOrderMapper orders;
    @Mock private TradeOrderItemMapper items;
    @Mock private DeliveryExpressService express;
    @InjectMocks private TradeOrderQueryServiceImpl service;

    @Test
    void orderItemAndTrackingAreScopedToOwner() {
        var order = new TradeOrderDO().setId(1L).setUserId(10L);
        var item = new TradeOrderItemDO().setId(2L).setOrderId(1L).setUserId(10L);
        when(orders.selectById(1L)).thenReturn(order);
        when(items.selectById(2L)).thenReturn(item);
        when(orders.selectByIdAndUserId(1L, 10L)).thenReturn(order);
        when(orders.selectByIdAndUserId(1L, 20L)).thenReturn(null);
        assertSame(order, service.getOrder(10L, 1L));
        assertNull(service.getOrder(20L, 1L));
        assertSame(item, service.getOrderItem(10L, 2L));
        assertNull(service.getOrderItem(20L, 2L));
        assertServiceException(() -> service.getExpressTrackList(1L, 20L), ORDER_NOT_FOUND);
        assertTrue(service.getExpressTrackList(1L, 10L).isEmpty());
        verifyNoInteractions(express);
    }
}
