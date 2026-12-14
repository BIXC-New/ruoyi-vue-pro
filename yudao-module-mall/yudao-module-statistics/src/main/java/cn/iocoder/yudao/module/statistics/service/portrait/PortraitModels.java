package cn.iocoder.yudao.module.statistics.service.portrait;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class PortraitModels {

    private PortraitModels() {}

    public enum Segment { NO_PURCHASE, NEW, ACTIVE, DORMANT, INACTIVE }

    public record Query(long tenantId, String appKey, LocalDateTime asOf,
                        LocalDateTime thirtyDays, LocalDateTime ninetyDays, Long userId, String segment) {}

    public record Overview(LocalDateTime asOf, long memberCount, List<Group> groups) {}

    @Data
    public static class Group {
        private Segment segment;
        private long count;
    }

    @Data
    public static class Row {
        private Long userId;
        private String nickname;
        private LocalDateTime registeredAt;
        private LocalDateTime firstPaidAt;
        private LocalDateTime lastPaidAt;
        private long paidOrderCount;
        private long paidAmount;
        private long refundAmount;
        private Segment segment;

        public long getNetAmount() {
            return paidAmount - refundAmount;
        }
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class Detail extends Row {
        // 仅双权限单人详情可查看既有档案；不用于分群或列表。
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate birthday;
        private Integer sex;
        private List<RecentOrder> recentOrders;
    }

    @Data
    public static class RecentOrder {
        private Long orderId;
        private LocalDateTime paidAt;
        private long paidAmount;
        private long refundAmount;
        private Integer status;
    }
}
