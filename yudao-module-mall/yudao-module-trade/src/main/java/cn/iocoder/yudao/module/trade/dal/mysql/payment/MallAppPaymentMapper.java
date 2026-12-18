package cn.iocoder.yudao.module.trade.dal.mysql.payment;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 租户商城应用的支付绑定、候选渠道及订单归属查询 Mapper。
 */
@Repository
@RequiredArgsConstructor
public class MallAppPaymentMapper {

    private final JdbcTemplate jdbcTemplate;

    private static final String ELIGIBLE = """
            FROM pay_app p JOIN pay_channel c ON c.app_id=p.id AND c.tenant_id=p.tenant_id
                 AND c.code IN ('wallet','wx_lite') AND c.status=0 AND c.deleted=0
            JOIN pay_app legacy ON legacy.tenant_id=p.tenant_id AND legacy.app_key=?
                 AND legacy.deleted=0
            WHERE p.tenant_id=? AND p.status=0 AND p.deleted=0
                 AND (SELECT COUNT(*) FROM pay_app d WHERE d.tenant_id=legacy.tenant_id
                      AND d.app_key=legacy.app_key AND d.deleted=0)=1
                 AND p.order_notify_url <> '' AND p.refund_notify_url <> ''
              AND (SELECT COUNT(*) FROM pay_channel one WHERE one.tenant_id=p.tenant_id AND one.app_id=p.id
                   AND one.code=c.code AND one.status=0 AND one.deleted=0)=1
            """;

    public List<Long> selectMallAppIds(long tenantId, long appId) {
        return jdbcTemplate.queryForList("SELECT id FROM promotion_mall_app WHERE tenant_id=? AND id=?",
                Long.class, tenantId, appId);
    }

    public List<BindingRow> selectBinding(long tenantId, long appId) {
        return jdbcTemplate.query("""
                SELECT b.pay_app_id, c.code FROM trade_mall_app_pay_binding b
                LEFT JOIN pay_channel c ON c.id=b.channel_id AND c.app_id=b.pay_app_id AND c.tenant_id=b.tenant_id
                WHERE b.tenant_id=? AND b.mall_app_id=?
                """, (rs, n) -> new BindingRow(rs.getLong(1), rs.getString(2)), tenantId, appId);
    }

    public List<ChannelRow> selectCandidates(long tenantId, String paymentKey) {
        return jdbcTemplate.query("""
                SELECT p.id,p.name,p.app_key,p.order_notify_url,p.refund_notify_url,c.id AS channel_id,c.code,
                       legacy.order_notify_url AS expected_order,legacy.refund_notify_url AS expected_refund
                """ + ELIGIBLE + " ORDER BY p.id",
                (rs, n) -> new ChannelRow(rs.getLong("id"), rs.getString("name"), rs.getString("app_key"),
                        rs.getLong("channel_id"), rs.getString("code"), rs.getString("order_notify_url"),
                        rs.getString("refund_notify_url"), rs.getString("expected_order"), rs.getString("expected_refund")),
                paymentKey, tenantId);
    }

    public void deleteBinding(long tenantId, long mallAppId) {
        jdbcTemplate.update("DELETE FROM trade_mall_app_pay_binding WHERE tenant_id=? AND mall_app_id=?",
                tenantId, mallAppId);
    }

    public void upsertBinding(long tenantId, long mallAppId, long payAppId, long channelId) {
        jdbcTemplate.update("""
                INSERT INTO trade_mall_app_pay_binding(tenant_id,mall_app_id,pay_app_id,channel_id) VALUES(?,?,?,?)
                ON DUPLICATE KEY UPDATE pay_app_id=VALUES(pay_app_id),channel_id=VALUES(channel_id)
                """, tenantId, mallAppId, payAppId, channelId);
    }

    public List<BoundChannel> selectEnabledBinding(long tenantId, long appId) {
        return jdbcTemplate.query("""
                SELECT b.pay_app_id,b.channel_id FROM trade_mall_app_pay_binding b
                JOIN promotion_mall_app a ON a.tenant_id=b.tenant_id AND a.id=b.mall_app_id AND a.enabled=TRUE
                WHERE b.tenant_id=? AND b.mall_app_id=?
                """, (rs, n) -> new BoundChannel(rs.getLong(1), rs.getLong(2)), tenantId, appId);
    }

    public List<OwnedChannel> selectCheckoutChannels(long tenantId, Long payOrderId, long appId, Long memberId) {
        return jdbcTemplate.query("""
                SELECT c.code,c.id FROM pay_order o
                JOIN pay_channel c ON c.tenant_id=o.tenant_id AND c.app_id=o.app_id AND c.id=o.mall_channel_id
                     AND c.status=0 AND c.deleted=0 AND c.code IN ('wallet','wx_lite')
                JOIN pay_app p ON p.id=o.app_id AND p.tenant_id=o.tenant_id AND p.status=0 AND p.deleted=0
                JOIN trade_order t ON t.pay_order_id=o.id AND t.tenant_id=o.tenant_id
                     AND t.deleted=0 AND t.user_id=o.user_id
                     AND o.merchant_order_id=CONCAT('', t.id)
                WHERE o.id=? AND o.tenant_id=? AND o.mall_app_id=? AND o.user_id=? AND o.user_type=1
                     AND o.status=0 AND o.deleted=0 AND t.status=0
                """,
                (rs, n) -> new OwnedChannel(rs.getString(1), rs.getLong(2)), payOrderId, tenantId, appId, memberId);
    }

    public record BindingRow(long payAppId, String channelCode) {
    }

    public record ChannelRow(long appId, String name, String appKey, long channelId, String code, String orderUrl,
                             String refundUrl, String expectedOrderUrl, String expectedRefundUrl) {
    }

    public record BoundChannel(long appId, long channelId) {
    }

    public record OwnedChannel(String code, long id) {
    }

}
