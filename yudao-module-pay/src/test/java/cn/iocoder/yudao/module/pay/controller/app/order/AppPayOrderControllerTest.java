package cn.iocoder.yudao.module.pay.controller.app.order;

import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import cn.iocoder.yudao.module.pay.controller.app.order.vo.AppPayOrderSubmitReqVO;
import cn.iocoder.yudao.module.pay.dal.dataobject.order.PayOrderDO;
import cn.iocoder.yudao.module.pay.enums.order.PayOrderStatusEnum;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;

import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.pay.enums.ErrorCodeConstants.PAY_ORDER_NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.*;

class AppPayOrderControllerTest extends BaseMockitoUnitTest {

    @InjectMocks
    private AppPayOrderController controller;
    @Mock
    private PayOrderService orderService;

    @Test
    void paymentDetailsAreVisibleOnlyToTheirOwner() {
        when(orderService.getOrder(1L)).thenReturn(new PayOrderDO().setId(1L).setUserId(8L).setUserType(1));
        when(orderService.getOrder(2L)).thenReturn(new PayOrderDO().setId(2L));
        when(orderService.getOrder(3L)).thenReturn(new PayOrderDO().setId(3L).setUserId(7L).setUserType(2));

        try (MockedStatic<WebFrameworkUtils> login = mockStatic(WebFrameworkUtils.class)) {
            login.when(WebFrameworkUtils::getLoginUserId).thenReturn(7L);
            login.when(WebFrameworkUtils::getLoginUserType).thenReturn(1);
            assertNull(controller.getOrder(1L, null, true).getData());
            assertNull(controller.getOrder(2L, null, true).getData());
            assertNull(controller.getOrder(3L, null, true).getData());
            assertNull(controller.getOrder(4L, null, true).getData());
            AppPayOrderSubmitReqVO request = new AppPayOrderSubmitReqVO();
            request.setId(2L);
            assertServiceException(() -> controller.submitPayOrder(request), PAY_ORDER_NOT_FOUND);
        }
        verify(orderService, never()).syncOrderQuietly(anyLong());
        verify(orderService, never()).submitOrder(any(), any());
    }

    @Test
    void syncReturnsLatestRefundAmount() {
        PayOrderDO pending = new PayOrderDO().setId(1L).setUserId(7L).setUserType(1)
                .setStatus(PayOrderStatusEnum.WAITING.getStatus());
        PayOrderDO refunded = new PayOrderDO().setId(1L).setStatus(PayOrderStatusEnum.REFUND.getStatus())
                .setPrice(100).setRefundPrice(30);
        when(orderService.getOrder(1L)).thenReturn(pending);
        when(orderService.getLatestOrder(1L)).thenReturn(refunded);

        try (MockedStatic<WebFrameworkUtils> login = mockStatic(WebFrameworkUtils.class)) {
            login.when(WebFrameworkUtils::getLoginUserId).thenReturn(7L);
            login.when(WebFrameworkUtils::getLoginUserType).thenReturn(1);
            var response = controller.getOrder(1L, null, true).getData();
            assertEquals(PayOrderStatusEnum.REFUND.getStatus(), response.getStatus());
            assertEquals(30L, response.getRefundPrice());
        }
        verify(orderService).syncOrderQuietly(1L);
    }

}
