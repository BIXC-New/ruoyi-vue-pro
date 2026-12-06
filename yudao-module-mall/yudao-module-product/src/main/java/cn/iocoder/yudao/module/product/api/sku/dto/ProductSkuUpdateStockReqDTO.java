package cn.iocoder.yudao.module.product.api.sku.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 商品 SKU 更新库存 Request DTO
 *
 * @author LeeYan9
 * @since 2022-08-26
 */
@Data
@NoArgsConstructor
public class ProductSkuUpdateStockReqDTO {

    /**
     * 商品 SKU
     */
    @NotNull(message = "商品 SKU 不能为空")
    private List<Item> items;

    public ProductSkuUpdateStockReqDTO(List<Item> items) {
        this.items = items;
    }

    private EventType eventType;
    private Long orderId;
    private String orderNo;
    private Long afterSaleId;
    private String afterSaleNo;
    private Integer afterSaleWay;

    public enum EventType {
        ORDER_DEDUCT(1), ORDER_CANCEL_RESTORE(2), AFTER_SALE_RESTORE(3);

        private final int code;

        EventType(int code) {
            this.code = code;
        }

        public int getCode() {
            return code;
        }
    }

    @Data
    public static class Item {

        /**
         * 商品 SKU 编号
         */
        @NotNull(message = "商品 SKU 编号不能为空")
        private Long id;
        private Long orderItemId;

        /**
         * 库存变化数量
         *
         * 正数：增加库存
         * 负数：扣减库存
         */
        @NotNull(message = "库存变化数量不能为空")
        private Integer incrCount;

    }

}
