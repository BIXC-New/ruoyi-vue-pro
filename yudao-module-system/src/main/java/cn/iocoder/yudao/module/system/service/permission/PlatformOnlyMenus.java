package cn.iocoder.yudao.module.system.service.permission;

import cn.iocoder.yudao.module.system.dal.dataobject.permission.MenuDO;
import java.util.Collection;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0;

/** 这些平台操作不能从租户套餐或可配置角色获得。菜单配置是展示，后端另行鉴权。 */
public final class PlatformOnlyMenus {
    private PlatformOnlyMenus() {}
    public static boolean contains(MenuDO menu) {
        return "infra/fileConfig/index".equals(menu.getComponent()) || (menu.getPermission() != null
                && menu.getPermission().startsWith("infra:file-config:"));
    }
    public static void validateAssignable(MenuService menus, Collection<Long> ids) {
        if (ids != null && !ids.isEmpty() && menus.getMenuList(ids).stream().anyMatch(PlatformOnlyMenus::contains)) {
            throw exception0(BAD_REQUEST.getCode(), "平台专用菜单不能分配给租户套餐或角色");
        }
    }
}
