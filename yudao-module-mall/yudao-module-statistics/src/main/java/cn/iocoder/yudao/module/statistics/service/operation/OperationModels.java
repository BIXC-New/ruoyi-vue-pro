package cn.iocoder.yudao.module.statistics.service.operation;

import lombok.Data;
import org.apache.fesod.sheet.annotation.ExcelProperty;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 交易资金口径，金额均为分；日期区间在服务层转为左闭右开。 */
public final class OperationModels {
    private OperationModels() {}

    public record Scope(Long tenantId, String appKey, LocalDateTime begin, LocalDateTime until) {}

    @Data
    public static class Totals {
        private Long paidOrderCount;
        private Long paidBuyerCount;
        private Long paidAmount;
        private Long refundCount;
        private Long refundAmount;
        private Long netAmount;
        private Long unattributedRefundAmount;
    }

    public record Summary(Long paidOrderCount, Long paidBuyerCount, Long paidAmount, Long refundCount,
                          Long refundAmount, Long netAmount, Long unattributedRefundAmount,
                          List<Day> daily, List<Breakdown> terminals, List<Breakdown> channels) {}

    @Data
    public static class Day {
        @com.fasterxml.jackson.annotation.JsonFormat(pattern = "yyyy-MM-dd", shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING)
        private LocalDate date;
        private Long paidOrderCount = 0L;
        private Long paidAmount = 0L;
        private Long refundCount = 0L;
        private Long refundAmount = 0L;
        private Long netAmount = 0L;
    }

    @Data
    public static class Breakdown {
        private String key;
        private Long paidOrderCount;
        private Long paidAmount;
    }

    @Data
    public static class Product {
        @ExcelProperty("SPU 编号")
        private Long spuId;
        @ExcelProperty("订单商品名")
        private String productName;
        @ExcelProperty("支付件数")
        private Long soldQuantity;
        @ExcelProperty("支付金额（分）")
        private Long paidAmount;
        @ExcelProperty("已归属退款（分）")
        private Long refundAmount;
        @ExcelProperty("净额（分）")
        private Long netAmount;
    }
}
