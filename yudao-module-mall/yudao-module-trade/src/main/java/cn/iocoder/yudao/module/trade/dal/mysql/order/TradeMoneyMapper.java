package cn.iocoder.yudao.module.trade.dal.mysql.order;

import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.ClosedPayment;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.RefundTrace;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;

@Mapper
public interface TradeMoneyMapper {

    // 支付单在独立事务提交：渠道报错后售后记录可能尚未回填 pay_refund_id，按完整商户键找回。
    @Select("""
            <script>
            SELECT a.id AS sale_id, r.id AS refund_id, r.channel_error_code AS error_code,
                   CASE WHEN a.refund_price = 0 AND a.pay_refund_id IS NULL THEN 'NOT_SENT'
                        WHEN p.id IS NULL OR app.id IS NULL OR p.status NOT IN (10, 20) THEN 'REVIEW'
                        WHEN r.id IS NULL AND a.pay_refund_id IS NULL AND p.price - p.refund_price &gt;= a.refund_price THEN 'NOT_SENT'
                        WHEN r.id IS NULL OR r.order_id != p.id OR r.merchant_order_id != p.merchant_order_id
                             OR r.refund_price != a.refund_price
                             OR (a.pay_refund_id IS NOT NULL AND r.id != a.pay_refund_id) THEN 'REVIEW'
                        WHEN r.status = 0 THEN 'WAITING' WHEN r.status = 10 THEN 'SUCCESS'
                        WHEN r.status = 20 AND p.price - p.refund_price &gt;= a.refund_price THEN 'FAILURE' ELSE 'REVIEW' END AS state
            FROM trade_after_sale a
            JOIN trade_order o ON o.id = a.order_id AND o.tenant_id = a.tenant_id AND o.user_id = a.user_id AND o.deleted = 0
            LEFT JOIN pay_order p ON p.id = o.pay_order_id AND p.tenant_id = a.tenant_id AND p.deleted = 0
                AND p.merchant_order_id = CAST(o.id AS BINARY) AND p.user_id = o.user_id AND p.user_type = 1
                AND p.price = o.pay_price
            LEFT JOIN pay_app app ON app.id = p.app_id AND app.tenant_id = p.tenant_id AND app.deleted = 0 AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL) OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL))
            LEFT JOIN pay_refund r ON r.app_id = app.id AND r.tenant_id = a.tenant_id AND r.deleted = 0
                AND r.merchant_refund_id = CAST(a.id AS BINARY)
            WHERE a.tenant_id = #{tenantId} AND a.deleted = 0 AND a.status = 40 AND a.id IN
                <foreach collection="saleIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<RefundTrace> selectRefundTraces(@Param("tenantId") Long tenantId, @Param("appKey") String appKey,
                                         @Param("saleIds") Collection<Long> saleIds);

    @Update("""
            UPDATE trade_after_sale SET pay_refund_id = #{refundId}
            WHERE tenant_id = #{tenantId} AND deleted = 0 AND id = #{saleId} AND status = 40 AND pay_refund_id IS NULL
            """)
    int bindMissingRefund(@Param("tenantId") Long tenantId, @Param("saleId") Long saleId, @Param("refundId") Long refundId);

    // 查询时不得锁住支付表：支付模块在独立事务中处理回调与退款。
    @Select("""
            <script>
            SELECT o.id AS order_id, o.user_id, o.pay_price AS order_price, p.id AS payment_id, p.price AS paid,
                   p.status AS payment_status, p.refund_price AS refunded, r.status AS refund_status,
                   r.refund_price AS refund_price,
                   (SELECT l.user_id FROM trade_order_log l WHERE l.tenant_id = o.tenant_id AND l.order_id = o.id
                        AND l.operate_type = 44 AND l.deleted = 0 ORDER BY l.id DESC LIMIT 1) AS owner_id
            FROM trade_order o
            JOIN pay_order p ON p.id = o.pay_order_id AND p.tenant_id = o.tenant_id AND p.deleted = 0
                 AND p.merchant_order_id = CAST(o.id AS BINARY) AND p.user_id = o.user_id AND p.user_type = 1
                AND p.price = o.pay_price
            JOIN pay_app app ON app.id = p.app_id AND app.tenant_id = p.tenant_id AND ((app.app_key = #{appKey} AND p.mall_app_id IS NULL AND p.mall_channel_id IS NULL) OR (p.mall_app_id IS NOT NULL AND p.mall_channel_id IS NOT NULL)) AND app.deleted = 0
            LEFT JOIN pay_refund r ON r.app_id = p.app_id AND r.order_id = p.id AND r.tenant_id = p.tenant_id
                 AND r.merchant_order_id = p.merchant_order_id AND r.merchant_refund_id = CONCAT('order-', CAST(o.id AS BINARY)) AND r.deleted = 0
            WHERE o.tenant_id = #{tenantId} AND o.status = 40 AND o.pay_status = 0 AND o.cancel_type IN (10, 30)
                AND o.deleted = 0 AND o.id IN
                <foreach collection="orderIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<ClosedPayment> selectClosedPayments(@Param("tenantId") Long tenantId, @Param("appKey") String appKey,
                                               @Param("orderIds") Collection<Long> orderIds);
}
