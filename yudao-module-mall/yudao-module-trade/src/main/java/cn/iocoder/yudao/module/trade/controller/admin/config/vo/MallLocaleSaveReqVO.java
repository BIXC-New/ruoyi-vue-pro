package cn.iocoder.yudao.module.trade.controller.admin.config.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Data
public class MallLocaleSaveReqVO {

    @Schema(description = "商城默认语言", example = "zh-CN")
    @NotNull(message = "请选择商城默认语言")
    @Pattern(regexp = "zh-CN|en", message = "商城默认语言只支持简体中文和英文")
    private String language;

}
