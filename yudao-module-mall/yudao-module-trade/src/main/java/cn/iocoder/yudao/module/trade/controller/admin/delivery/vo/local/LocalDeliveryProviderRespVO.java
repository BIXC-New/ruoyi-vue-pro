package cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.local;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "管理后台 - 跑腿服务商配置响应")
public record LocalDeliveryProviderRespVO(
        @Schema(description = "配置编号", example = "1") Long id,
        @Schema(description = "服务商编码", example = "local-runner") String provider,
        @Schema(description = "服务商名称", example = "同城跑腿") String name,
        @Schema(description = "是否启用") Boolean enabled,
        @Schema(description = "是否已保存 API Key") boolean apiKeyConfigured) {
}
