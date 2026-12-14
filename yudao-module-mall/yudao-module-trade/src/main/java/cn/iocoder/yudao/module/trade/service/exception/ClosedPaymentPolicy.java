package cn.iocoder.yudao.module.trade.service.exception;

import java.util.Objects;

/**
 * 关单只检查未支付的交易，绝不将其改回待发货。上游状态未知、部分退款或对账不符时禁止退款。
 * 只有支付单累计退款与同一笔原路退款同时对平，才认定已退清。
 */
public final class ClosedPaymentPolicy {

    private ClosedPaymentPolicy() {}

    public enum Action { RETRY_CLOSE, REFUND, PENDING, REVIEW, RESOLVED }

    public static Action decide(Integer orderPrice, Integer paid, Integer paymentStatus,
                                Integer refunded, Integer refundStatus, Integer refundPrice) {
        if (paid == null || paid <= 0 || !paid.equals(orderPrice) || refunded == null) {
            return Action.REVIEW;
        }
        if (Objects.equals(paymentStatus, 30) && refunded == 0 && refundStatus == null && refundPrice == null) {
            return Action.RESOLVED;
        }
        if (Objects.equals(paymentStatus, 0) && refunded == 0 && refundStatus == null && refundPrice == null) {
            return Action.RETRY_CLOSE;
        }
        if (Objects.equals(paymentStatus, 20) && paid.equals(refunded)
                && Objects.equals(refundStatus, 10) && paid.equals(refundPrice)) {
            return Action.RESOLVED;
        }
        if (!Objects.equals(paymentStatus, 10) || refunded != 0) {
            return Action.REVIEW;
        }
        if (refundStatus == null && refundPrice == null) {
            return Action.REFUND;
        }
        if (!paid.equals(refundPrice)) {
            return Action.REVIEW;
        }
        if (Objects.equals(refundStatus, 20)) {
            return Action.REFUND;
        }
        return Objects.equals(refundStatus, 0) ? Action.PENDING : Action.REVIEW;
    }
}
