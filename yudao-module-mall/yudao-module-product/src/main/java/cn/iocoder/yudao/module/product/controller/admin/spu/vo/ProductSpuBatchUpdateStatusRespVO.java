package cn.iocoder.yudao.module.product.controller.admin.spu.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

@Schema(description = "管理后台 - 商品 SPU 批量更新状态 Response VO")
@Data
@Accessors(chain = true)
public class ProductSpuBatchUpdateStatusRespVO {

    private Integer updatedCount;
    private Integer unchangedCount;

}
