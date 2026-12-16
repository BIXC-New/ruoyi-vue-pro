package cn.iocoder.yudao.module.trade.service.delivery;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoLogDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryAutoLogMapper;
import cn.iocoder.yudao.module.trade.service.message.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDateTime;
import static org.mockito.Mockito.*;

class DeliveryUnknownAlertTest {
    @Test
    void lockedRecheckSkipsFreshResolvedAndAlreadyQueuedRows() {
        var service = new DeliveryAutoTransactions();
        var mapper = mock(DeliveryAutoLogMapper.class);
        var messages = mock(TradeMessageService.class);
        var outbox = mock(TradeLifecycleOutbox.class);
        ReflectionTestUtils.setField(service, "logMapper", mapper);
        ReflectionTestUtils.setField(service, "tradeMessageService", messages);
        ReflectionTestUtils.setField(service, "tradeLifecycleOutbox", outbox);
        var cutoff = LocalDateTime.now().minusMinutes(30);
        var row = new DeliveryAutoLogDO().setId(8L).setStatus("UNKNOWN").setDeliveryType(1)
                .setOrderId(2L).setOrderNo("synthetic-2");
        when(mapper.selectByIdForUpdate(8L)).thenReturn(row);
        TenantContextHolder.setTenantId(7L);
        try {
            row.setCreateTime(cutoff.plusSeconds(1));
            service.notifyOverdueUnknown(8L, cutoff);
            row.setCreateTime(cutoff);
            row.setPlatformTaskId("callback");
            service.notifyOverdueUnknown(8L, cutoff);
            verifyNoInteractions(messages);
            row.setPlatformTaskId(null);
            service.notifyOverdueUnknown(8L, cutoff);
            row.setNotificationStatus("QUEUED");
            service.notifyOverdueUnknown(8L, cutoff);
            verify(messages).publish(new TradeLifecycleEvent(TradeLifecycleEvent.Type.AUTO_DELIVERY_FAILED,
                    7L, 2L, "synthetic-2", null, null, 8L));
            verify(outbox).refreshIncident(7L, 8L);
            verifyNoMoreInteractions(messages);
        } finally {
            TenantContextHolder.clear();
        }
    }
}
