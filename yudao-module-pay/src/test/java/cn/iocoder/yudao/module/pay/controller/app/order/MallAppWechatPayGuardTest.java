package cn.iocoder.yudao.module.pay.controller.app.order;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.web.core.util.MallAppWechatCompatibility;
import cn.iocoder.yudao.module.pay.controller.app.order.vo.AppPayOrderSubmitReqVO;
import cn.iocoder.yudao.module.pay.enums.PayChannelEnum;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MallAppWechatPayGuardTest {
    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void unsafeWechatRequestsDeniedBeforeOrderLookupButVerifiedWalletStillRuns() {
        var service = mock(PayOrderService.class);
        var controller = new AppPayOrderController();
        ReflectionTestUtils.setField(controller, "payOrderService", service);
        var request = new MockHttpServletRequest();
        request.addHeader(MallAppWechatCompatibility.HEADER, "fixture-app");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        for (var channel : PayChannelEnum.values()) {
            if (!channel.name().startsWith("WX_")) {
                continue;
            }
            var input = new AppPayOrderSubmitReqVO();
            input.setId(42L);
            input.setChannelCode(channel.getCode());
            var error = assertThrows(ServiceException.class, () -> controller.submitPayOrder(input));
            assertEquals(channel == PayChannelEnum.WX_LITE
                    ? cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN.getCode()
                    : MallAppWechatCompatibility.WECHAT_APP_NOT_READY.getCode(), error.getCode());
        }
        verifyNoInteractions(service);

        cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext.bind(request,71L);
        var mini = new AppPayOrderSubmitReqVO();
        mini.setId(42L);
        mini.setChannelCode(PayChannelEnum.WX_LITE.getCode());
        assertEquals(cn.iocoder.yudao.module.pay.enums.ErrorCodeConstants.PAY_ORDER_NOT_FOUND.getCode(),
                assertThrows(ServiceException.class, () -> controller.submitPayOrder(mini)).getCode());
        verifyNoInteractions(service);

        var wallet = new AppPayOrderSubmitReqVO();
        wallet.setId(42L);
        wallet.setChannelCode(PayChannelEnum.WALLET.getCode());
        var noOrder = assertThrows(ServiceException.class, () -> controller.submitPayOrder(wallet));
        assertNotEquals(MallAppWechatCompatibility.WECHAT_APP_NOT_READY.getCode(), noOrder.getCode());
        verify(service).getOrder(42L);
    }
}
