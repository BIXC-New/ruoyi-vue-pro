package cn.iocoder.yudao.module.trade.service.exception;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.module.pay.api.order.PayOrderApi;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.enums.order.PayOrderStatusEnum;
import cn.iocoder.yudao.module.pay.enums.refund.PayRefundStatusEnum;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderExceptionMapper;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.getRequiredTenantId;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;
import static cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.*;

@Service
@Slf4j
public class TradeOrderExceptionService {
    @Resource
    private TradeMoneyService money;
    @Resource private TradeOrderExceptionMapper mapper;
    @Resource private TradeOrderProperties properties;
    @Resource private SecurityFrameworkService security;
    @Resource private TradeOrderQueryService orders;
    @Resource private TradeOrderUpdateService orderUpdates;
    @Resource private AfterSaleService afterSales;
    @Resource private PayOrderApi payOrders;
    @Resource private PayRefundApi payRefunds;

    @Value("${yudao.trade.order.exception.paid-unsynced-minutes:5}")
    private int paidMinutes;
    @Value("${yudao.trade.order.exception.ship-overdue-minutes:2880}")
    private int shipMinutes;
    @Value("${yudao.trade.order.exception.refund-overdue-minutes:1440}")
    private int refundMinutes;

    @jakarta.annotation.PostConstruct
    void validateThresholds() {
        if (paidMinutes < 1 || shipMinutes < 1 || refundMinutes < 1) {
            throw new IllegalArgumentException("异常订单超时阈值必须为正整数分钟");
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Result page(Query query) {
        boolean canAfterSale = security.hasPermission("trade:after-sale:query");
        boolean canPayOrder = security.hasPermission("pay:order:query");
        boolean canPayRefund = security.hasPermission("pay:refund:query");
        query.setOrderNo(trimmed(query.getOrderNo()));
        query.setAfterSaleNo(trimmed(query.getAfterSaleNo()));
        query.setPayNo(trimmed(query.getPayNo()));
        if ((query.getAfterSaleNo() != null && !canAfterSale)
                || (query.getPayNo() != null && !canPayOrder && !canPayRefund)) {
            throw exception(FORBIDDEN);
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime paidCutoff = now.minusMinutes(paidMinutes);
        LocalDateTime shipCutoff = now.minusMinutes(shipMinutes);
        LocalDateTime refundCutoff = now.minusMinutes(refundMinutes);
        String appKey = properties.getPayAppKey();
        long tenantId = getRequiredTenantId();
        if (log.isDebugEnabled() && query.getPageNo() == 1 && query.getType() == null
                && query.getOrderNo() == null && query.getAfterSaleNo() == null && query.getPayNo() == null) {
            mapper.selectIncompleteSources(tenantId, appKey).stream()
                    .filter(count -> count.getTotal() > 0)
                    .forEach(count -> log.debug("[orderExceptionDataQuality][租户({}) 类型({}) 不完整记录({})]",
                            tenantId, count.getType(), count.getTotal()));
        }
        Map<Type, Long> counts = new EnumMap<>(Type.class);
        for (Type type : Type.values()) {
            counts.put(type, 0L);
        }
        mapper.selectCounts(tenantId, query, appKey, paidCutoff, shipCutoff, refundCutoff, paidMinutes, shipMinutes,
                refundMinutes, canAfterSale, canPayOrder, canPayRefund)
                .forEach(count -> counts.put(count.getType(), count.getTotal()));
        long total = query.getType() == null ? counts.values().stream().mapToLong(Long::longValue).sum()
                : counts.get(query.getType());
        long offset = (query.getPageNo() - 1L) * query.getPageSize();
        List<Row> rows = total <= offset ? List.of()
                : mapper.selectRows(tenantId, query, appKey, paidCutoff, shipCutoff, refundCutoff, paidMinutes, shipMinutes,
                        refundMinutes, canAfterSale, canPayOrder, canPayRefund, query.getPageSize(), offset);
        if (canPayOrder) {
            money.fillClosedPaymentActions(rows);
        }
        for (int index = 0; index < rows.size(); index++) {
            Row row = rows.get(index);
            row.setRowKey(row.getType().name() + "-" + (offset + index));
            row.setTargetType(row.getAfterSaleId() == null ? "TRADE_ORDER" : "AFTER_SALE");
            row.setTargetId(row.getAfterSaleId() == null ? row.getOrderId() : row.getAfterSaleId());
            row.setOverdueSeconds(Duration.between(row.getDueAt(), now).getSeconds());
            if (!canPayOrder) {
                row.setPayOrderId(null).setPayOrderNo(null);
            }
            if (!canPayRefund) {
                row.setPayRefundId(null).setPayRefundNo(null);
            }
        }
        return new Result(now, Map.of(Type.PAID_UNSYNCED, paidMinutes, Type.CLOSE_PENDING, paidMinutes, Type.SHIP_OVERDUE, shipMinutes,
                Type.REFUND_OVERDUE, refundMinutes), counts, new PageResult<>(rows, total));
    }

    private static String trimmed(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public boolean canSyncPaid(TradeOrderDO order) {
        return security.hasPermission("trade:order:update") && TradeOrderStatusEnum.isUnpaid(order.getStatus())
                && !Boolean.TRUE.equals(order.getPayStatus()) && validPaid(order);
    }

    private boolean validPaid(TradeOrderDO order) {
        if (order.getPayOrderId() == null || mapper.matchesPayment(getRequiredTenantId(), order.getId(), properties.getPayAppKey()) != 1) {
            return false;
        }
        var payment = payOrders.getOrder(order.getPayOrderId());
        return payment != null && PayOrderStatusEnum.isSuccess(payment.getStatus())
                && Objects.equals(payment.getPrice(), order.getPayPrice());
    }

    public Long verifiedOrderRefund(Long orderId, Long refundId) {
        return refundId != null && security.hasPermission("pay:refund:query")
                && mapper.matchesRefund(getRequiredTenantId(), orderId, refundId, "order-" + orderId, properties.getPayAppKey()) == 1
                ? refundId : null;
    }

    public boolean canSyncRefunded(AfterSaleDO afterSale) {
        return security.hasPermission("trade:after-sale:refund")
                && Objects.equals(afterSale.getStatus(), AfterSaleStatusEnum.WAIT_REFUND.getStatus())
                && validRefund(afterSale);
    }

    private boolean validRefund(AfterSaleDO sale) {
        if (sale.getPayRefundId() == null || mapper.matchesRefund(getRequiredTenantId(), sale.getOrderId(), sale.getPayRefundId(),
                sale.getId().toString(), properties.getPayAppKey()) != 1) {
            return false;
        }
        var refund = payRefunds.getRefund(sale.getPayRefundId());
        return refund != null && PayRefundStatusEnum.isSuccess(refund.getStatus())
                && Objects.equals(refund.getRefundPrice(), sale.getRefundPrice());
    }

    public PaidResult syncPaid(Long id) {
        TradeOrderDO order = orders.getOrder(id);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (order.getPayOrderId() == null
                || mapper.matchesPayment(getRequiredTenantId(), id, properties.getPayAppKey()) != 1) {
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_ORDER_ID_ERROR);
        }
        var payment = payOrders.getOrder(order.getPayOrderId());
        if (payment == null || !PayOrderStatusEnum.isSuccess(payment.getStatus())) {
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_ORDER_STATUS_NOT_SUCCESS);
        }
        if (!Objects.equals(payment.getPrice(), order.getPayPrice())) {
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_PRICE_NOT_MATCH);
        }
        Long paymentId = order.getPayOrderId();
        long startedAt = System.nanoTime();
        if (Boolean.TRUE.equals(order.getPayStatus())) {
            return paidResult(order, "ALREADY_SYNCED");
        }
        try {
            orderUpdates.updateOrderPaid(id, paymentId);
        } catch (ServiceException e) {
            TradeOrderDO latest = orders.getOrder(id);
            if (latest != null && Objects.equals(latest.getPayOrderId(), paymentId)
                    && Boolean.TRUE.equals(latest.getPayStatus())) {
                return paidResult(latest, "ALREADY_SYNCED");
            }
            throw e;
        }
        log.info("[syncPaid][管理员({}) 同步订单({}) 支付单({}) 耗时({}ms)]", getLoginUserId(), id, paymentId,
                (System.nanoTime() - startedAt) / 1_000_000);
        return paidResult(orders.getOrder(id), "SYNCED");
    }

    private static PaidResult paidResult(TradeOrderDO order, String result) {
        return new PaidResult(order.getId(), order.getStatus(), order.getPayStatus(), result);
    }

    public RefundResult syncRefunded(Long id) {
        AfterSaleDO sale = afterSales.getAfterSale(id);
        if (sale == null) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (sale.getPayRefundId() == null && Objects.equals(sale.getStatus(), AfterSaleStatusEnum.WAIT_REFUND.getStatus())) {
            // 渠道已成功而业务事务此前回滚，只能从完整、唯一匹配的支付记录恢复绑定。
            money.recoverSuccessfulRefund(id);
            sale = afterSales.getAfterSale(id);
        }
        if (sale == null || !validRefund(sale)) {
            throw exception(AFTER_SALE_REFUND_FAIL_REFUND_ORDER_ID_ERROR);
        }
        Long refundId = sale.getPayRefundId();
        long startedAt = System.nanoTime();
        if (Objects.equals(sale.getStatus(), AfterSaleStatusEnum.COMPLETE.getStatus())) {
            return refundResult(sale, "ALREADY_SYNCED");
        }
        try {
            afterSales.updateAfterSaleRefunded(id, sale.getOrderId(), refundId);
        } catch (ServiceException e) {
            AfterSaleDO latest = afterSales.getAfterSale(id);
            if (latest != null && Objects.equals(latest.getPayRefundId(), refundId)
                    && Objects.equals(latest.getStatus(), AfterSaleStatusEnum.COMPLETE.getStatus())) {
                return refundResult(latest, "ALREADY_SYNCED");
            }
            throw e;
        }
        log.info("[syncRefunded][管理员({}) 同步售后({}) 退款单({}) 耗时({}ms)]", getLoginUserId(), id, refundId,
                (System.nanoTime() - startedAt) / 1_000_000);
        return refundResult(afterSales.getAfterSale(id), "SYNCED");
    }

    private static RefundResult refundResult(AfterSaleDO sale, String result) {
        return new RefundResult(sale.getId(), sale.getStatus(), result);
    }
}
