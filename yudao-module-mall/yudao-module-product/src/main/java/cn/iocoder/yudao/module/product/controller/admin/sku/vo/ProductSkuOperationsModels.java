package cn.iocoder.yudao.module.product.controller.admin.sku.vo;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuUpdateStockReqDTO.EventType;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuDO;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;
import java.util.List;

public final class ProductSkuOperationsModels {
    private ProductSkuOperationsModels() {}

    public static class OperationsPageQuery extends PageParam {
        public OperationsPageQuery() {
            setPageSize(20);
        }

        @Override
        @Max(100)
        public Integer getPageSize() {
            return super.getPageSize();
        }
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class LowStockQuery extends OperationsPageQuery {
        @Positive private Long categoryId;
        @Min(0) @Max(1) @NotNull private Integer spuStatus = 1;
        @Size(max = 128) private String spuName;
        @Positive private Long skuId;
        @Size(max = 64) private String barCode;
        @Min(0) @NotNull private Integer threshold = 10;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class StockLogQuery extends OperationsPageQuery {
        @NotNull @Positive private Long skuId;
        private EventType eventType;
        @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime startTime;
        @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime endTime;
    }

    @Data
    public static class LowStockRow {
        private Long skuId;
        private Long spuId;
        private String spuName;
        private Integer spuStatus;
        private Long categoryId;
        private String categoryName;
        private List<ProductSkuDO.Property> properties;
        private String barCode;
        private Integer stock;

        public void setPropertiesJson(String json) {
            properties = json == null ? List.of() : JsonUtils.parseArray(json, ProductSkuDO.Property.class);
        }
    }

    public record CategoryRow(Long id, Long parentId, String name) {}
    public record LowStockPage(List<LowStockRow> list, long total, int threshold) {}
    public record StockLogPage(List<StockLogRow> list, long total, LocalDateTime coverageStartAt) {}
    public record StockLogRow(Long id, Long skuId, Long spuId, LocalDateTime createTime, EventType eventType,
                              Integer delta, Integer stockBefore, Integer stockAfter,
                              Long orderId, String orderNo, Long orderItemId, Long afterSaleId,
                              String afterSaleNo, Integer afterSaleWay) {}
}
