package cn.iocoder.yudao.module.pay.controller.app.order;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext;
import cn.iocoder.yudao.module.pay.controller.admin.order.vo.PayOrderSubmitRespVO;
import cn.iocoder.yudao.module.pay.controller.app.order.vo.AppPayOrderSubmitReqVO;
import cn.iocoder.yudao.module.pay.dal.dataobject.order.PayOrderDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.wallet.PayWalletDO;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import cn.iocoder.yudao.module.pay.service.wallet.PayWalletService;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MallScopedWalletPayControllerTest {
    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
    }

    @Test
    void scopedOrderRequiresSameVerifiedAppAndUsesServerWalletOnly() {
        var order = mock(PayOrderService.class);
        var wallet = mock(PayWalletService.class);
        var controller = new AppPayOrderController();
        ReflectionTestUtils.setField(controller, "payOrderService", order);
        ReflectionTestUtils.setField(controller, "payWalletService", wallet);
        when(order.getOrder(91L)).thenReturn(new PayOrderDO().setId(91L).setUserId(51L)
                .setUserType(1).setMallAppId(71L).setMallChannelId(61L).setStatus(0));
        var request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(51L).setTenantId(7L)
                .setUserType(UserTypeEnum.MEMBER.getValue()), request);
        var input = new AppPayOrderSubmitReqVO();
        input.setId(91L);
        input.setChannelCode("wallet");
        input.setChannelExtras(Map.of("walletId", "999", "fixture", "client-supplied"));
        assertThrows(ServiceException.class, () -> controller.submitPayOrder(input));
        MallPaymentAppContext.bind(request,72L);
        assertThrows(ServiceException.class, () -> controller.submitPayOrder(input));
        assertNull(controller.getOrder(91L, null, true).getData());
        verifyNoInteractions(wallet);
        verify(order, never()).syncOrderQuietly(anyLong());
        verify(order, never()).submitOrder(any(), any());

        MallPaymentAppContext.bind(request,71L);
        when(wallet.getOrCreateWallet(51L, 1)).thenReturn(new PayWalletDO().setId(81L));
        when(order.submitOrder(eq(input), any())).thenReturn(new PayOrderSubmitRespVO());
        assertTrue(controller.submitPayOrder(input).isSuccess());
        assertEquals(Map.of("walletId","81"),input.getChannelExtras());
        verify(order).submitOrder(eq(input), any());
    }
}
