package cn.iocoder.yudao.module.pay.service.refund;

import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.pay.dal.dataobject.order.PayOrderDO;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.pay.dal.dataobject.app.PayAppDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.refund.PayRefundDO;
import cn.iocoder.yudao.module.pay.dal.mysql.refund.PayRefundMapper;
import cn.iocoder.yudao.module.pay.dal.redis.no.PayNoRedisDAO;
import cn.iocoder.yudao.module.pay.dal.redis.refund.PayRefundLockRedisDAO;
import cn.iocoder.yudao.module.pay.framework.pay.config.PayProperties;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.PayClient;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.dto.refund.PayRefundRespDTO;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDateTime;
import java.util.function.Supplier;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class MallOriginalRefundScopeTest {
    @Test
    void historicOwnershipFieldsMayBeAbsentButScopedRowsRequireExactOwner() {
        var request = new PayRefundCreateReqDTO().setUserId(42L).setUserType(1).setMerchantOrderId("90");
        var payment = new PayOrderDO().setMerchantOrderId("90");
        assertTrue(PayRefundServiceImpl.matchesOriginalOwner(request, payment));
        payment.setUserId(9L);
        assertFalse(PayRefundServiceImpl.matchesOriginalOwner(request, payment));
        payment.setUserId(42L).setMallAppId(1L).setMallChannelId(2L);
        assertFalse(PayRefundServiceImpl.matchesOriginalOwner(request, payment));
        payment.setUserType(1);
        assertTrue(PayRefundServiceImpl.matchesOriginalOwner(request, payment));
        payment.setMerchantOrderId("91");
        assertFalse(PayRefundServiceImpl.matchesOriginalOwner(request, payment));
    }

    @Test
    void actualRefundServiceUsesLinkedApplicationChannelAndCallbackSnapshot() {
        var service = new PayRefundServiceImpl();
        var payments = mock(PayOrderService.class);
        var apps = mock(PayAppService.class);
        var channels = mock(PayChannelService.class);
        var mapper = mock(PayRefundMapper.class);
        var lock = mock(PayRefundLockRedisDAO.class);
        var ids = mock(PayNoRedisDAO.class);
        var client = mock(PayClient.class);
        var properties = new PayProperties();
        properties.setRefundNotifyUrl("https://fixture.invalid/provider");
        ReflectionTestUtils.setField(service, "orderService", payments);
        ReflectionTestUtils.setField(service, "appService", apps);
        ReflectionTestUtils.setField(service, "channelService", channels);
        ReflectionTestUtils.setField(service, "refundMapper", mapper);
        ReflectionTestUtils.setField(service, "refundLockRedisDAO", lock);
        ReflectionTestUtils.setField(service, "noRedisDAO", ids);
        ReflectionTestUtils.setField(service, "payProperties", properties);

        var payment = new PayOrderDO().setId(91L).setAppId(11L).setMallAppId(71L).setMallChannelId(61L)
                .setChannelId(61L).setChannelCode("wallet").setMerchantOrderId("90").setNo("fixture-order")
                .setUserId(42L).setUserType(1).setStatus(10).setPrice(100).setRefundPrice(0)
                .setMallRefundNotifyUrl("https://fixture.invalid/original-callback");
        when(payments.getOrder(91L)).thenReturn(payment);
        when(payments.getOrder(11L, "90")).thenReturn(payment);
        when(apps.validPayApp(11L)).thenReturn(new PayAppDO().setId(11L).setAppKey("old-source")
                .setRefundNotifyUrl("https://fixture.invalid/changed"));
        when(channels.validPayChannel(61L)).thenReturn(new PayChannelDO().setId(61L).setAppId(11L));
        when(channels.getPayClient(61L)).thenReturn(client);
        when(ids.generate(anyString())).thenReturn("fixture-refund");
        when(lock.lock(eq(91L), anyLong(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(2)).get());
        doAnswer(call -> {
            var saved = ((PayRefundDO) call.getArgument(0)).setId(81L);
            when(mapper.selectById(81L)).thenReturn(saved);
            return 1;
        }).when(mapper).insert(any(PayRefundDO.class));

        var request = new PayRefundCreateReqDTO().setPayOrderId(91L).setAppKey("default-mall")
                .setUserId(42L).setUserType(1).setMerchantOrderId("90").setMerchantRefundId("fixture-sale")
                .setPrice(30).setReason("fixture");
        assertEquals(81L, service.createRefund(request));
        verify(apps).validPayApp(11L);
        verify(apps, never()).validPayApp(anyString());
        verify(channels).validPayChannel(61L);
        verify(client).unifiedRefund(argThat(req -> req.getOutTradeNo().equals("fixture-order")
                && req.getRefundPrice() == 30 && req.getNotifyUrl().equals("https://fixture.invalid/provider/61")));
        verify(mapper).insert(argThat((PayRefundDO refund) -> refund.getAppId().equals(11L) && refund.getChannelId().equals(61L)
                && refund.getOrderId().equals(91L)
                && refund.getNotifyUrl().equals("https://fixture.invalid/original-callback")));
    }

    @Test
    void wrongOriginalChannelCannotSendAnyRefundStateForSamePayApp() {
        var service = new PayRefundServiceImpl();
        var mapper = mock(PayRefundMapper.class);
        ReflectionTestUtils.setField(service, "refundMapper", mapper);
        when(mapper.selectByAppIdAndNo(11L, "fixture")).thenReturn(new PayRefundDO().setChannelId(61L));
        var different = new PayChannelDO().setAppId(11L).setId(62L);
        for (var result : java.util.List.of(
                PayRefundRespDTO.waitingOf("fixture-channel", "fixture", null),
                PayRefundRespDTO.successOf("fixture-channel", LocalDateTime.now(), "fixture", null),
                PayRefundRespDTO.failureOf("FAIL", "fixture", "fixture", null))) {
            assertThrows(ServiceException.class, () -> service.notifyRefund(different, result));
        }
        verify(mapper, times(3)).selectByAppIdAndNo(11L, "fixture");
        verifyNoMoreInteractions(mapper);
    }
}
