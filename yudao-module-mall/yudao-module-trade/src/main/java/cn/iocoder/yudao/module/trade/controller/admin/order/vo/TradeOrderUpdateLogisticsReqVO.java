package cn.iocoder.yudao.module.trade.controller.admin.order.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Schema(description = "管理后台 - 订单修改物流 Request VO")
@Data
@EqualsAndHashCode(callSuper = true)
public class TradeOrderUpdateLogisticsReqVO extends TradeOrderDeliveryReqVO {

    @Schema(description = "修改原因", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "修改原因不能为空")
    @Size(max = 100, message = "修改原因不能超过 100 字")
    private String reason;

}
