package cn.iocoder.yudao.module.promotion.controller.admin.diy.vo.template;

import cn.iocoder.yudao.module.promotion.util.DiyTranslations;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.ToString;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import jakarta.validation.constraints.AssertTrue;

@Schema(description = "管理后台 - 装修模板属性更新 Request VO")
@Data
@ToString(callSuper = true)
public class DiyTemplatePropertyUpdateRequestVO {

    @Schema(description = "装修模板编号", requiredMode = Schema.RequiredMode.REQUIRED, example = "31209")
    @NotNull(message = "装修模板编号不能为空")
    private Long id;

    @Schema(description = "模板属性，JSON 格式", example = "{}")
    private String property;

    @Schema(description = "按语言配置的商城展示内容")
    private Map<String, Map<String, String>> translations;

    @AssertTrue(message = "装修属性或译文必须提供，且装修属性必须是 JSON 对象")
    @JsonIgnore
    public boolean isPropertyUpdateValid() {
        return DiyTranslations.isValidPropertyUpdate(property, translations);
    }

}
