package cn.iocoder.yudao.module.trade.service.message;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.api.notify.NotifyMessageSendApi;
import cn.iocoder.yudao.module.trade.dal.mysql.message.TradeLifecycleOutboxMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TradeLifecycleOutboxTest {
    @Test
    void retryOnlyDefinitelyUnsentRowsOfTheSelectedTenantAndIncident() {
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(
                "jdbc:h2:mem:retryIncident;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("CREATE TABLE trade_lifecycle_outbox (tenant_id BIGINT, subject_id BIGINT, event_type VARCHAR(40),"
                + "status VARCHAR(16), send_id BIGINT, attempts INT, available_at TIMESTAMP)");
        for (String status : List.of("BLOCKED", "FAILED", "UNKNOWN", "SUBMITTED", "SENT")) {
            jdbc.update("INSERT INTO trade_lifecycle_outbox VALUES(7,8,'AUTO_DELIVERY_FAILED',?,NULL,5,NULL)", status);
        }
        jdbc.execute("INSERT INTO trade_lifecycle_outbox VALUES(9,8,'AUTO_DELIVERY_FAILED','FAILED',NULL,5,NULL),"
                + "(7,8,'AUTO_DELIVERY_FAILED','FAILED',23,5,NULL),(7,9,'AUTO_DELIVERY_FAILED','FAILED',NULL,5,NULL)");
        var outbox = new TradeLifecycleOutbox();
        ReflectionTestUtils.setField(outbox, "outboxMapper", new TradeLifecycleOutboxMapper(jdbc));
        assertEquals(true, outbox.retryBlockedIncident(7, 8));
        assertEquals(false, outbox.retryBlockedIncident(7, 8));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM trade_lifecycle_outbox WHERE status='PENDING' AND attempts=0", Integer.class));
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM trade_lifecycle_outbox WHERE status='FAILED'", Integer.class));
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM trade_lifecycle_outbox WHERE status IN ('UNKNOWN','SUBMITTED','SENT')", Integer.class));
    }

    @Test
    void rollbackErasesEventAndDuplicateEventStillSendsOnceToOwnMember() {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:lifecycle;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                CREATE TABLE trade_lifecycle_outbox (
                  id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, event_type VARCHAR(40) NOT NULL,
                  subject_id BIGINT NOT NULL, order_id BIGINT NOT NULL, order_no VARCHAR(64) NOT NULL,
                  after_sale_id BIGINT, member_id BIGINT, incident_id BIGINT, recipient_id BIGINT NOT NULL,
                  channel VARCHAR(20) NOT NULL, template_code VARCHAR(100) NOT NULL, status VARCHAR(16) NOT NULL,
                  send_id BIGINT, attempts INT DEFAULT 0, available_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                  UNIQUE (tenant_id,event_type,subject_id,recipient_id,channel))
                """);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var mockSender = mock(TradeLifecycleChannelSender.class);
        when(mockSender.sendBuyer("INBOX", "trade_lifecycle_order_created_buyer", 42L,
                Map.of("orderId", 9L, "orderNo", "synthetic-9"))).thenAnswer(call -> {
            assertEquals(7L, TenantContextHolder.getTenantId());
            return 33L;
        });
        var outbox = new TradeLifecycleOutbox();
        ReflectionTestUtils.setField(outbox, "outboxMapper", new TradeLifecycleOutboxMapper(jdbc));
        ReflectionTestUtils.setField(outbox, "environment", new MockEnvironment());
        ReflectionTestUtils.setField(outbox, "transaction", tx);
        ReflectionTestUtils.setField(outbox, "sender", mockSender);
        ReflectionTestUtils.setField(outbox, "notify", mock(NotifyMessageSendApi.class));
        var event = new TradeLifecycleEvent(TradeLifecycleEvent.Type.ORDER_CREATED, 7L, 9L,
                "synthetic-9", null, 42L, null);
        tx.executeWithoutResult(status -> {
            outbox.append(event);
            status.setRollbackOnly();
        });
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM trade_lifecycle_outbox", Integer.class));
        tx.executeWithoutResult(status -> {
            outbox.append(event);
            outbox.append(event);
        });
        verifyNoInteractions(mockSender);
        outbox.deliverBatch();
        outbox.deliverBatch();
        outbox.deliverBatch();
        assertEquals(List.of("EXPANDED", "SENT"),
                jdbc.queryForList("SELECT status FROM trade_lifecycle_outbox ORDER BY id", String.class));
        verify(mockSender, times(1)).sendBuyer(eq("INBOX"), anyString(), eq(42L), anyMap());
        verifyNoMoreInteractions(mockSender);
    }
}
