package cn.iocoder.yudao.module.product.controller.admin.spu.vo;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Schema(description = "管理后台 - 商品 SPU 批量更新状态 Request VO")
@Data
public class ProductSpuBatchUpdateStatusReqVO {

    @Schema(description = "商品编号列表", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "商品编号不能为空")
    @Size(max = 100, message = "最多选择 100 个商品")
    private List<@NotNull(message = "商品编号不能为空") @Positive Long> ids;

    @Schema(description = "商品状态", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    @NotNull(message = "商品状态不能为空")
    @Min(0)
    @Max(1)
    private Integer status;

}
