package cn.iocoder.yudao.module.trade.service.delivery;

import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoLogDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryAutoLogMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.Kd100DeliveryShipmentClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DeliveryAutoCallbackAcceptanceTest {
    private static final long LOG_ID = 31L;
    private static final String CONTENT = "{\"data\":{\"orderId\":\"test-order\"}}";
    private static final String SALT = "fixture-only";
    private final DeliveryAutoLogMapper mapper = mock(DeliveryAutoLogMapper.class);
    private final DeliveryAutoService service = new DeliveryAutoService();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "logMapper", mapper);
    }

    @Test
    void persistsFirstAcceptedTaskAndAcknowledgesItsDuplicateWithoutAnotherWrite() {
        var registered = record().setPlatformOrderId("test-order").setPlatformTaskId("test-task");
        when(mapper.selectById(LOG_ID)).thenReturn(record(), registered);
        when(mapper.acceptCallbackTask(eq(LOG_ID), eq("test-task"), eq("test-order"), any())).thenReturn(true);
        assertTrue(acknowledge());
        assertTrue(acknowledge());
        verify(mapper, times(1)).acceptCallbackTask(eq(LOG_ID), eq("test-task"), eq("test-order"), any());
    }

    @Test
    void acknowledgesConcurrentRegistrationOfSameTask() {
        when(mapper.selectById(LOG_ID)).thenReturn(record(),
                record().setPlatformOrderId("test-order").setPlatformTaskId("test-task"));
        assertTrue(acknowledge());
    }

    @Test
    void doesNotAcknowledgeAnUnappliedCallbackForClosedTask() {
        var closed = record().setStatus("FAILED");
        when(mapper.selectById(LOG_ID)).thenReturn(closed);
        assertFalse(acknowledge());
    }

    private DeliveryAutoLogDO record() {
        return new DeliveryAutoLogDO().setId(LOG_ID).setStatus("UNKNOWN")
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType())
                .setProvider(Kd100DeliveryShipmentClient.PROVIDER).setCallbackSalt(SALT);
    }

    private boolean acknowledge() {
        return service.acknowledgeCallback(LOG_ID, "test-task", DigestUtil.md5Hex(CONTENT + SALT), CONTENT);
    }
}
