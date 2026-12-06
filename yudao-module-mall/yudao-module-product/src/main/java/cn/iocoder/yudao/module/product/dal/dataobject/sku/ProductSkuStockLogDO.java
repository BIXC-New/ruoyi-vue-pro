package cn.iocoder.yudao.module.product.dal.dataobject.sku;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("product_sku_stock_log")
public class ProductSkuStockLogDO extends TenantBaseDO {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long skuId;
    private Long spuId;
    private Integer eventType;
    private String eventKey;
    private Integer delta;
    private Integer stockBefore;
    private Integer stockAfter;
    private Long orderId;
    private String orderNo;
    private Long orderItemId;
    private Long afterSaleId;
    private String afterSaleNo;
    private Integer afterSaleWay;
}
