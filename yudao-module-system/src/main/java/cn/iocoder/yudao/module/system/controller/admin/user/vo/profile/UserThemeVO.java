package cn.iocoder.yudao.module.system.controller.admin.user.vo.profile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 身份字段只作会话一致性校验；颜色仅允许十六进制，派生样式由界面重新计算。 */
public record UserThemeVO(@NotNull Long userId, @NotNull Long tenantId,
                          @NotNull @Valid Preference theme) {

    private static final String COLOR = "#[0-9a-fA-F]{3}(?:[0-9a-fA-F]{3})?";
    private static final String LAYOUT = "sidebar-nav|sidebar-mixed-nav|header-nav|header-sidebar-nav|mixed-nav|header-mixed-nav";

    public record Preference(@NotNull @Pattern(regexp = LAYOUT) String layout, Boolean dark,
                             @Pattern(regexp = COLOR) String primaryColor,
                             @Pattern(regexp = COLOR) String menuColor,
                             @Pattern(regexp = COLOR) String headerColor) {
        public static final Preference DEFAULT = new Preference("sidebar-nav", null, null, null, null);
    }
}
