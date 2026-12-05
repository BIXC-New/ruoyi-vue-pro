package cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.local;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

@Data
@ToString(exclude = "apiKey")
@Schema(description = "管理后台 - 跑腿服务商配置保存请求")
public class LocalDeliveryProviderSaveReqVO {

    @Schema(description = "服务商编码，创建后固定", example = "local-runner")
    @NotBlank(message = "服务商编码不能为空")
    @Pattern(regexp = "[a-z0-9][a-z0-9_-]{0,31}", message = "服务商编码须以小写字母或数字开头，最多32位")
    private String provider;

    @Schema(description = "服务商名称", example = "同城跑腿")
    @NotBlank(message = "服务商名称不能为空")
    @Size(max = 64, message = "服务商名称最多64个字符")
    private String name;

    @Schema(description = "是否启用供门店选择", example = "true")
    @NotNull(message = "启用状态不能为空")
    private Boolean enabled;

    @Schema(description = "服务商 API Key，编辑时留空保留原值", accessMode = Schema.AccessMode.WRITE_ONLY)
    private String apiKey;

}
