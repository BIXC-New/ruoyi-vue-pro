package cn.iocoder.yudao.module.trade.service.exception;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import java.util.Map;

public final class TradeOrderExceptionModels {
    private TradeOrderExceptionModels() {}

    public enum Type { CLOSE_PENDING, PAID_UNSYNCED, SHIP_OVERDUE, REFUND_OVERDUE }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class Query extends PageParam {
        private Type type;
        @Size(max = 64) private String orderNo;
        @Size(max = 64) private String afterSaleNo;
        @Size(max = 64) private String payNo;

        public Query() {
            setPageSize(20);
        }

        @Override
        @Max(100)
        public Integer getPageSize() {
            return super.getPageSize();
        }
    }

    @Data
    public static class Row {
        private Type type;
        private String rowKey;
        private Long orderId;
        private String orderNo;
        private Integer orderStatus;
        private Long afterSaleId;
        private String afterSaleNo;
        private Integer afterSaleStatus;
        private Long payOrderId;
        private String payOrderNo;
        private Long payRefundId;
        private String payRefundNo;
        private String paymentState;
        private String refundState;
        private Integer amountFen;
        private LocalDateTime sinceAt;
        private LocalDateTime dueAt;
        private Long overdueSeconds;
        private String reasonCode;
        private Long ownerId;
        private Boolean mine;
        private ClosedPaymentPolicy.Action paymentAction;
        private String targetType;
        private Long targetId;
    }

    @Data
    public static class Count {
        private Type type;
        private Long total;
    }

    public record Result(LocalDateTime asOf, Map<Type, Integer> thresholds,
                         Map<Type, Long> counts, PageResult<Row> page) {}
    @Data
    public static class ClosedPayment {
        private Long orderId;
        private Long userId;
        private Long paymentId;
        private Integer orderPrice;
        private Integer paid;
        private Integer paymentStatus;
        private Integer refunded;
        private Integer refundStatus;
        private Integer refundPrice;
        private Long ownerId;

        public ClosedPaymentPolicy.Action action() {
            return ClosedPaymentPolicy.decide(orderPrice, paid, paymentStatus, refunded, refundStatus, refundPrice);
        }
    }

    @Data
    public static class RefundTrace {
        private Long saleId;
        private Long refundId;
        private String state;
        private String errorCode;
    }

    public record PaymentRequest(@NotNull @Positive Long id, @NotNull @Positive Long paymentId,
                                 @NotNull @Positive Integer amountFen, @Positive Long previousOwnerId) {}

    public record SyncRequest(@NotNull @Positive Long id) {}
    public record PaidResult(Long id, Integer orderStatus, Boolean payStatus, String result) {}
    public record RefundResult(Long id, Integer afterSaleStatus, String result) {}
}
