package cn.iocoder.yudao.module.system.service.permission;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.dal.dataobject.tenant.TenantDO;
import cn.iocoder.yudao.module.system.service.tenant.TenantService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlatformAdminGuardTest {
    PermissionService roles = mock(PermissionService.class);
    TenantService tenants = mock(TenantService.class);
    @AfterEach
    void clear() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }
    LoginUser login(UserTypeEnum type) {
        var u = new LoginUser().setId(11L).setUserType(type.getValue()).setTenantId(31L);
        SecurityFrameworkUtils.setLoginUser(u, new MockHttpServletRequest());
        TenantContextHolder.setTenantId(31L);
        return u;
    }
    @Test
    void sharedConfigNeedsSystemTenantAndRealRole() {
        var guard = new PlatformAdminGuard(roles, tenants, true);
        var u = login(UserTypeEnum.ADMIN);
        when(roles.hasAnyRoles(11L, "super_admin")).thenReturn(true);
        when(tenants.getTenant(31L)).thenReturn(new TenantDO().setPackageId(111L));
        assertFalse(guard.isPlatformAdmin());
        when(tenants.getTenant(31L)).thenReturn(new TenantDO().setPackageId(TenantDO.PACKAGE_ID_SYSTEM));
        assertTrue(guard.isPlatformAdmin());
        u.setVisitTenantId(32L);
        assertFalse(guard.isPlatformAdmin());
        u.setVisitTenantId(null);
        TenantContextHolder.setTenantId(32L);
        assertFalse(guard.isPlatformAdmin());
    }
    @Test
    void singleTenantStillRequiresARealAdministrator() {
        var guard = new PlatformAdminGuard(roles, tenants, false);
        assertFalse(guard.isPlatformAdmin());
        login(UserTypeEnum.MEMBER);
        assertFalse(guard.isPlatformAdmin());
        login(UserTypeEnum.ADMIN);
        assertFalse(guard.isPlatformAdmin());
        when(roles.hasAnyRoles(11L, "super_admin")).thenReturn(true);
        assertTrue(guard.isPlatformAdmin());
        verifyNoInteractions(tenants);
    }
}
