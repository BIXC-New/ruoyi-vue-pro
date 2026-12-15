package cn.iocoder.yudao.module.trade.dal.mysql.order;

import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.Count;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.Query;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.Row;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface TradeOrderExceptionMapper {
    String SOURCES = """

            SELECT 'PAID_UNSYNCED' AS type, o.id AS entity_id, o.id AS order_id, o.no AS order_no,
                   o.status AS order_status, NULL AS after_sale_id, NULL AS after_sale_no, NULL AS after_sale_status,
                   p.id AS pay_order_id, p.no AS pay_order_no, NULL AS pay_refund_id, NULL AS pay_refund_no,
                   CASE p.status WHEN 10 THEN 'SUCCESS' WHEN 20 THEN 'REFUND' END AS payment_state, NULL AS refund_state,
                   p.price AS amount_fen, p.success_time AS since_at,
                   TIMESTAMPADD(MINUTE, #{paidMinutes}, p.success_time) AS due_at,
                   CASE WHEN o.status = 40 THEN 'TRADE_CLOSED'
                        WHEN p.status = 20 THEN 'PAYMENT_ALREADY_REFUNDED'
                        WHEN NOT (p.price &lt;=&gt; o.pay_price) THEN 'PAYMENT_AMOUNT_MISMATCH'
                        ELSE 'PAYMENT_SYNC_PENDING' END AS reason_code
            FROM trade_order o JOIN pay_order p ON o.pay_order_id = p.id AND p.tenant_id = o.tenant_id
              AND p.merchant_order_id = CAST(o.id AS BINARY) AND p.deleted = 0
            JOIN pay_app app ON app.id = p.app_id AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL) OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL))
              AND app.tenant_id = p.tenant_id AND app.deleted = 0
            WHERE o.tenant_id = #{tenantId} AND o.deleted = 0 AND COALESCE(o.pay_status, 0) = 0 AND p.status IN (10, 20)
              AND p.success_time &lt;= #{paidCutoff}
              AND NOT (o.status = 40 AND p.status = 20 AND p.refund_price = p.price AND p.price = o.pay_price
                  AND COALESCE(p.user_id, -1) = o.user_id AND COALESCE(p.user_type, -1) = 1
                  AND EXISTS (SELECT 1 FROM pay_refund done WHERE done.order_id = p.id AND done.app_id = p.app_id
                     AND done.tenant_id = p.tenant_id AND done.deleted = 0 AND done.status = 10
                     AND done.merchant_order_id = p.merchant_order_id AND done.merchant_refund_id = CONCAT('order-', CAST(o.id AS BINARY))
                     AND done.refund_price = p.price))
            UNION ALL
            SELECT 'CLOSE_PENDING', o.id, o.id, o.no, o.status, NULL, NULL, NULL,
                   p.id, p.no, NULL, NULL, 'WAITING', NULL, p.price, o.cancel_time,
                   TIMESTAMPADD(MINUTE, #{paidMinutes}, o.cancel_time), 'CLOSE_STILL_WAITING'
            FROM trade_order o JOIN pay_order p ON p.id = o.pay_order_id AND p.tenant_id = o.tenant_id
              AND p.merchant_order_id = CAST(o.id AS BINARY) AND p.deleted = 0
            JOIN pay_app app ON app.id = p.app_id AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL) OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL))
              AND app.tenant_id = p.tenant_id AND app.deleted = 0
            WHERE o.tenant_id = #{tenantId} AND o.deleted = 0 AND o.status = 40 AND o.pay_status = 0
              AND o.cancel_type IN (10, 30) AND o.cancel_time &lt;= #{paidCutoff} AND p.status = 0
            UNION ALL
            SELECT 'SHIP_OVERDUE', o.id, o.id, o.no, o.status, NULL, NULL, NULL,
                   CASE WHEN app.id IS NOT NULL THEN p.id END, CASE WHEN app.id IS NOT NULL THEN p.no END,
                   NULL, NULL, 'SUCCESS', NULL, o.pay_price, o.pay_time,
                   TIMESTAMPADD(MINUTE, #{shipMinutes}, o.pay_time),
                   CASE WHEN o.refund_status != 0 THEN 'SHIPMENT_REFUND_BLOCKED'
                        WHEN o.type = 3 AND NOT EXISTS (
                            SELECT 1 FROM promotion_combination_record combo
                            WHERE combo.order_id = o.id AND combo.user_id = o.user_id
                              AND combo.tenant_id = o.tenant_id AND combo.deleted = 0 AND combo.status = 1
                        ) THEN 'SHIPMENT_COMBINATION_PENDING'
                        ELSE 'SHIPMENT_PENDING' END
            FROM trade_order o LEFT JOIN pay_order p ON o.pay_order_id = p.id AND p.tenant_id = o.tenant_id
              AND p.merchant_order_id = CAST(o.id AS BINARY) AND p.deleted = 0
            LEFT JOIN pay_app app ON app.id = p.app_id AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL) OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL))
              AND app.tenant_id = p.tenant_id AND app.deleted = 0
            WHERE o.tenant_id = #{tenantId} AND o.deleted = 0 AND o.pay_status = 1 AND o.status = 10 AND o.delivery_type = 1
              AND o.delivery_time IS NULL AND o.pay_time &lt;= #{shipCutoff}
            UNION ALL
            SELECT 'REFUND_OVERDUE', r.id, o.id, o.no, o.status, a.id, a.no, a.status,
                   p.id, p.no, r.id, r.no, CASE p.status WHEN 10 THEN 'SUCCESS' WHEN 20 THEN 'REFUND' END,
                   CASE r.status WHEN 0 THEN 'WAITING' WHEN 20 THEN 'FAILURE' ELSE 'SUCCESS' END,
                   r.refund_price, r.create_time, CASE WHEN r.status = 20 THEN r.create_time ELSE TIMESTAMPADD(MINUTE, #{refundMinutes}, r.create_time) END,
                   CASE WHEN r.status = 20 THEN 'CHANNEL_REFUND_FAILED'
                        WHEN r.status = 0 THEN 'CHANNEL_REFUND_PENDING' ELSE 'AFTER_SALE_SYNC_PENDING' END
            FROM trade_order o JOIN pay_order p ON o.pay_order_id = p.id AND p.tenant_id = o.tenant_id
              AND p.merchant_order_id = CAST(o.id AS BINARY) AND p.deleted = 0
            JOIN pay_app app ON app.id = p.app_id AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL) OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL))
              AND app.tenant_id = p.tenant_id AND app.deleted = 0
            JOIN pay_refund r ON r.order_id = p.id AND r.app_id = p.app_id AND r.tenant_id = p.tenant_id
              AND r.merchant_order_id = p.merchant_order_id AND r.deleted = 0
            LEFT JOIN trade_after_sale a ON (a.pay_refund_id = r.id OR a.pay_refund_id IS NULL) AND a.order_id = o.id
              AND r.merchant_refund_id = CAST(a.id AS BINARY) AND a.tenant_id = o.tenant_id AND a.deleted = 0
            WHERE o.tenant_id = #{tenantId} AND o.deleted = 0 AND (r.create_time &lt;= #{refundCutoff} OR r.status = 20)
              AND ((r.status IN (0, 20) AND o.pay_status = 1 AND r.merchant_refund_id = CONCAT('order-', CAST(o.id AS BINARY)))
                   OR (#{canAfterSale} = TRUE AND a.id IS NOT NULL AND a.status = 40 AND r.status IN (0, 10, 20)))
            """;
    String FILTERS = """

            <where>
              <if test="query.orderNo != null">AND exceptions.order_no = #{query.orderNo}</if>
              <if test="query.afterSaleNo != null">AND exceptions.after_sale_no = #{query.afterSaleNo}</if>
              <if test="query.payNo != null">
                AND ((#{canPayOrder} = TRUE AND exceptions.pay_order_no = #{query.payNo})
                  OR (#{canPayRefund} = TRUE AND exceptions.pay_refund_no = #{query.payNo}))
              </if>
            </where>
            """;

    @Select("<script> SELECT * FROM (SELECT * FROM (" + SOURCES + ") exceptions " + FILTERS
            + ") filtered <where><if test='query.type != null'>type = #{query.type}</if></where>"
            + " ORDER BY due_at, type, entity_id LIMIT #{limit} OFFSET #{offset}</script>")
    List<Row> selectRows(@Param("tenantId") long tenantId, @Param("query") Query query, @Param("appKey") String appKey,
                      @Param("paidCutoff") LocalDateTime paidCutoff, @Param("shipCutoff") LocalDateTime shipCutoff,
                      @Param("refundCutoff") LocalDateTime refundCutoff, @Param("paidMinutes") int paidMinutes,
                      @Param("shipMinutes") int shipMinutes, @Param("refundMinutes") int refundMinutes,
                      @Param("canAfterSale") boolean canAfterSale, @Param("canPayOrder") boolean canPayOrder,
                      @Param("canPayRefund") boolean canPayRefund, @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT exceptions.type, COUNT(*) AS total FROM (" + SOURCES + ") exceptions "
            + FILTERS + " GROUP BY exceptions.type</script>")
    List<Count> selectCounts(@Param("tenantId") long tenantId, @Param("query") Query query, @Param("appKey") String appKey,
                      @Param("paidCutoff") LocalDateTime paidCutoff, @Param("shipCutoff") LocalDateTime shipCutoff,
                      @Param("refundCutoff") LocalDateTime refundCutoff, @Param("paidMinutes") int paidMinutes,
                      @Param("shipMinutes") int shipMinutes, @Param("refundMinutes") int refundMinutes,
                      @Param("canAfterSale") boolean canAfterSale, @Param("canPayOrder") boolean canPayOrder,
                      @Param("canPayRefund") boolean canPayRefund);

    @Select("""
            SELECT 'PAID_UNSYNCED' AS type, COUNT(*) AS total
            FROM pay_order p
            JOIN pay_app app ON app.id = p.app_id AND app.tenant_id = p.tenant_id
                 AND app.deleted = 0
            LEFT JOIN trade_order o ON o.pay_order_id = p.id AND o.tenant_id = p.tenant_id AND o.deleted = 0
            WHERE p.tenant_id = #{tenantId} AND p.deleted = 0 AND p.status IN (10, 20)
              AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL)
                   OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL
                       AND o.id IS NOT NULL AND p.merchant_order_id = CAST(o.id AS BINARY)))
              AND (o.id IS NULL OR (COALESCE(o.pay_status, 0) = 0
                        AND (p.success_time IS NULL OR p.merchant_order_id != CAST(o.id AS BINARY))))
            UNION ALL
            SELECT 'SHIP_OVERDUE', COUNT(*) FROM trade_order o
            WHERE o.tenant_id = #{tenantId} AND o.deleted = 0 AND o.pay_status = 1
              AND o.status = 10 AND o.delivery_type = 1 AND o.delivery_time IS NULL AND o.pay_time IS NULL
            UNION ALL
            SELECT 'REFUND_OVERDUE', COUNT(*) FROM pay_refund r
            JOIN pay_app app ON app.id = r.app_id AND app.tenant_id = r.tenant_id
                 AND app.deleted = 0
            LEFT JOIN pay_order p ON p.id = r.order_id AND p.app_id = r.app_id AND p.tenant_id = r.tenant_id
                 AND p.merchant_order_id = r.merchant_order_id AND p.deleted = 0
            LEFT JOIN trade_order o ON o.pay_order_id = p.id AND o.tenant_id = p.tenant_id AND o.deleted = 0
                 AND p.merchant_order_id = CAST(o.id AS BINARY)
            LEFT JOIN trade_after_sale a ON a.order_id = o.id AND a.pay_refund_id = r.id AND a.tenant_id = o.tenant_id
                 AND r.merchant_refund_id = CAST(a.id AS BINARY) AND a.deleted = 0
            WHERE r.tenant_id = #{tenantId} AND r.deleted = 0 AND r.status = 0
              AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL)
                   OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL AND o.id IS NOT NULL))
              AND (r.create_time IS NULL OR o.id IS NULL
                   OR (a.id IS NULL AND r.merchant_refund_id != CONCAT('order-', CAST(o.id AS BINARY))))
            """)
    List<Count> selectIncompleteSources(@Param("tenantId") long tenantId, @Param("appKey") String appKey);

    @Select("""
            SELECT COUNT(*) FROM trade_order o
            JOIN pay_order p ON p.id = o.pay_order_id AND p.tenant_id = o.tenant_id AND p.deleted = 0
                 AND p.merchant_order_id = CAST(o.id AS BINARY)
            JOIN pay_app app ON app.id = p.app_id AND app.tenant_id = p.tenant_id AND app.deleted = 0
            WHERE o.tenant_id = #{tenantId} AND o.id = #{orderId} AND o.deleted = 0 AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL) OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL))
            """)
    int matchesPayment(@Param("tenantId") long tenantId, @Param("orderId") long orderId, @Param("appKey") String appKey);

    @Select("""
            SELECT COUNT(*) FROM trade_order o
            JOIN pay_order p ON p.id = o.pay_order_id AND p.tenant_id = o.tenant_id AND p.deleted = 0
                 AND p.merchant_order_id = CAST(o.id AS BINARY)
            JOIN pay_app app ON app.id = p.app_id AND app.tenant_id = p.tenant_id AND app.deleted = 0
            JOIN pay_refund r ON r.order_id = p.id AND r.app_id = p.app_id AND r.tenant_id = p.tenant_id
                 AND r.merchant_order_id = p.merchant_order_id AND r.deleted = 0
            WHERE o.tenant_id = #{tenantId} AND o.id = #{orderId} AND o.deleted = 0 AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL) OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL))
                AND r.id = #{refundId} AND r.merchant_refund_id = #{merchantRefundId}
            """)
    int matchesRefund(@Param("tenantId") long tenantId, @Param("orderId") long orderId, @Param("refundId") long refundId,
                      @Param("merchantRefundId") String merchantRefundId, @Param("appKey") String appKey);
}
