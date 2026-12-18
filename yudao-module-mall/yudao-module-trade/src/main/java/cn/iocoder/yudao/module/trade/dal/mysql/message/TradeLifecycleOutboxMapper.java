package cn.iocoder.yudao.module.trade.dal.mysql.message;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 交易通知发件箱 Mapper。调度器跨租户领取待处理记录，业务重试按租户和异常单定位。
 */
@Repository
@RequiredArgsConstructor
public class TradeLifecycleOutboxMapper {

    private final JdbcTemplate jdbcTemplate;

    public void insertEvent(String eventType, Long tenantId, Long subjectId, Long orderId, String orderNo,
                            Long afterSaleId, Long memberId, Long incidentId, long recipientId, String channel,
                            String templateCode, String status) {
        jdbcTemplate.update("""
                INSERT INTO trade_lifecycle_outbox
                    (tenant_id,event_type,subject_id,order_id,order_no,after_sale_id,member_id,incident_id,
                     recipient_id,channel,template_code,status)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                ON DUPLICATE KEY UPDATE id=id
                """,
                tenantId, eventType, subjectId, orderId, orderNo, afterSaleId, memberId, incidentId,
                recipientId, channel, templateCode, status);
    }

    public List<Long> selectPendingIds() {
        return jdbcTemplate.queryForList("""
                SELECT id FROM trade_lifecycle_outbox
                WHERE status = 'PENDING' AND available_at <= CURRENT_TIMESTAMP
                ORDER BY id LIMIT 50
                """, Long.class);
    }

    public void postponeAfterFailure(long id) {
        jdbcTemplate.update("""
                UPDATE trade_lifecycle_outbox
                SET attempts = attempts + 1, available_at = DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 5 MINUTE),
                    status = IF(attempts >= 5, 'FAILED', 'PENDING')
                WHERE id = ? AND status = 'PENDING'
                """, id);
    }

    public List<IncidentKey> selectFailedIncidents(long id) {
        return jdbcTemplate.query("""
                SELECT tenant_id, incident_id FROM trade_lifecycle_outbox
                WHERE id = ? AND status = 'FAILED' AND incident_id IS NOT NULL
                """,
                (rs, n) -> new IncidentKey(rs.getLong(1), rs.getLong(2)), id);
    }

    public List<PendingTask> lockPending(long id) {
        return jdbcTemplate.query("""
                SELECT tenant_id, event_type, order_id, order_no, after_sale_id, member_id, incident_id,
                       recipient_id, channel, template_code
                FROM trade_lifecycle_outbox
                WHERE id = ? AND status = 'PENDING' AND available_at <= CURRENT_TIMESTAMP
                FOR UPDATE
                """,
                (rs, n) -> new PendingTask(rs.getLong("tenant_id"), rs.getString("event_type"),
                        rs.getLong("order_id"), rs.getString("order_no"), rs.getObject("after_sale_id", Long.class),
                        rs.getObject("member_id", Long.class), rs.getObject("incident_id", Long.class),
                        rs.getLong("recipient_id"), rs.getString("channel"), rs.getString("template_code")), id);
    }

    public int retryUnsentIncident(long tenantId, long incidentId) {
        return jdbcTemplate.update("""
                UPDATE trade_lifecycle_outbox SET status='PENDING', attempts=0, available_at=CURRENT_TIMESTAMP
                WHERE tenant_id=? AND event_type='AUTO_DELIVERY_FAILED' AND subject_id=?
                  AND status IN ('BLOCKED','FAILED') AND send_id IS NULL
                """, tenantId, incidentId);
    }

    public void updateStatus(long taskId, String status, Long sendId) {
        jdbcTemplate.update("UPDATE trade_lifecycle_outbox SET status = ?, send_id = ? WHERE id = ?", status, sendId, taskId);
    }

    public List<String> selectIncidentStates(long tenantId, long incidentId) {
        return jdbcTemplate.queryForList("""
                SELECT status FROM trade_lifecycle_outbox
                WHERE tenant_id=? AND event_type='AUTO_DELIVERY_FAILED' AND subject_id=?
                """, String.class, tenantId, incidentId);
    }

    public void updateIncidentStatus(long tenantId, long incidentId, String status) {
        jdbcTemplate.update("""
                UPDATE trade_delivery_auto_log SET notification_status=?
                WHERE tenant_id=? AND id=? AND deleted=0
                """, status, tenantId, incidentId);
    }

    public record IncidentKey(long tenantId, long incidentId) {
    }

    public record PendingTask(long tenantId, String eventType, long orderId, String orderNo, Long afterSaleId,
                              Long memberId, Long incidentId, long recipientId, String channel, String templateCode) {
    }

}
