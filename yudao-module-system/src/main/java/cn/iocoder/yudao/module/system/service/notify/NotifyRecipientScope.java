package cn.iocoder.yudao.module.system.service.notify;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Objects;

/** Role recipients belong to the administrator's own tenant, not to a visited tenant. */
@Component("notifyRecipientScope")
public class NotifyRecipientScope {
    private final boolean multiTenant;

    public NotifyRecipientScope(@Value("${yudao.tenant.enable:true}") boolean multiTenant) {
        this.multiTenant = multiTenant;
    }

    // Traditional single-tenant installations may send directly but cannot configure a made-up tenant.
    public boolean maySend() {
        LoginUser actor = SecurityFrameworkUtils.getLoginUser();
        return isOwnTenant() || (actor != null && actor.getId() != null
                && UserTypeEnum.ADMIN.getValue().equals(actor.getUserType()) && !multiTenant
                && TenantContextHolder.getTenantId() == null && !TenantContextHolder.isIgnore()
                && !SecurityFrameworkUtils.skipPermissionCheck());
    }

    public boolean isOwnTenant() {
        LoginUser actor = SecurityFrameworkUtils.getLoginUser();
        return multiTenant && actor != null && actor.getId() != null && UserTypeEnum.ADMIN.getValue().equals(actor.getUserType())
                && actor.getTenantId() != null && Objects.equals(actor.getTenantId(), TenantContextHolder.getTenantId())
                && !TenantContextHolder.isIgnore() && !SecurityFrameworkUtils.skipPermissionCheck();
    }
}
