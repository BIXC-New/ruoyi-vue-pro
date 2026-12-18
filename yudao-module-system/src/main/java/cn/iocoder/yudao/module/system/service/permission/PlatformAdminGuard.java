package cn.iocoder.yudao.module.system.service.permission;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.dal.dataobject.tenant.TenantDO;
import cn.iocoder.yudao.module.system.enums.permission.RoleCodeEnum;
import cn.iocoder.yudao.module.system.service.tenant.TenantService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.Objects;

/** 全平台资源不能只根据租户套餐、菜单或切租户时跳过的普通权限判定。 */
@Component("platformAdminGuard")
public class PlatformAdminGuard {
    private final PermissionService permissions;
    private final TenantService tenants;
    private final boolean multiTenant;

    public PlatformAdminGuard(PermissionService permissions, TenantService tenants,
                              @Value("${yudao.tenant.enable:true}") boolean multiTenant) {
        this.permissions = permissions;
        this.tenants = tenants;
        this.multiTenant = multiTenant;
    }

    public boolean isPlatformAdmin() {
        LoginUser user = SecurityFrameworkUtils.getLoginUser();
        if (user == null || user.getId() == null || !UserTypeEnum.ADMIN.getValue().equals(user.getUserType())
                || user.getVisitTenantId() != null || TenantContextHolder.isIgnore()) {
            return false;
        }
        if (multiTenant) {
            if (user.getTenantId() == null || !Objects.equals(user.getTenantId(), TenantContextHolder.getTenantId())) {
                return false;
            }
            TenantDO tenant = tenants.getTenant(user.getTenantId());
            if (tenant == null || !TenantDO.PACKAGE_ID_SYSTEM.equals(tenant.getPackageId())) {
                return false;
            }
        }
        return permissions.hasAnyRoles(user.getId(), RoleCodeEnum.SUPER_ADMIN.getCode());
    }
}
