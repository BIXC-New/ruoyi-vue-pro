package cn.iocoder.yudao.framework.tenant.core.web;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.service.TenantFrameworkService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantVisitPolicyTest {

    private final TenantFrameworkService tenants = mock(TenantFrameworkService.class);
    private final SecurityFrameworkService roles = mock(SecurityFrameworkService.class);
    private final TenantVisitContextInterceptor interceptor = new TenantVisitContextInterceptor(tenants, roles);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void clean() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void memberIdCollisionDoesNotInheritAdminRole() {
        var request = request(2);
        var account = authenticate(UserTypeEnum.MEMBER, request);
        assertDenied(request, account);
        verifyNoInteractions(roles, tenants);
    }

    @Test
    void permissionAloneDoesNotElevateOrdinaryAdminInAnotherTenant() {
        var request = request(2);
        var account = authenticate(UserTypeEnum.ADMIN, request);
        when(roles.hasAnyPermissions("system:tenant:visit")).thenReturn(true);
        assertDenied(request, account);
        verify(roles).hasRole("super_admin");
        verifyNoInteractions(tenants);
    }

    @Test
    void approvedSuperAdminUsesValidatedTargetAndRestoresContext() {
        var request = request(2);
        var account = authenticate(UserTypeEnum.ADMIN, request);
        allowSuperAdmin();
        assertTrue(interceptor.preHandle(request, response, this));
        verify(tenants).validTenant(2L);
        assertEquals(2L, TenantContextHolder.getTenantId());
        assertEquals(2L, account.getVisitTenantId());
        interceptor.afterCompletion(request, response, this, null);
        assertEquals(1L, TenantContextHolder.getTenantId());
        assertNull(account.getVisitTenantId());
    }

    @Test
    void deniedTargetIsNotInstalledInContext() {
        var request = request(2);
        var account = authenticate(UserTypeEnum.ADMIN, request);
        allowSuperAdmin();
        var error = new ServiceException(403, "Fixture target unavailable");
        doThrow(error).when(tenants).validTenant(2L);
        assertSame(error, assertThrows(ServiceException.class,
                () -> interceptor.preHandle(request, response, this)));
        assertEquals(1L, TenantContextHolder.getTenantId());
        assertNull(account.getVisitTenantId());
    }

    @Test
    void sameTenantDoesNotNeedSwitchPermission() {
        var request = request(1);
        var account = authenticate(UserTypeEnum.MEMBER, request);
        assertTrue(interceptor.preHandle(request, response, this));
        assertEquals(1L, TenantContextHolder.getTenantId());
        assertNull(account.getVisitTenantId());
        verifyNoInteractions(roles, tenants);
    }

    private void allowSuperAdmin() {
        when(roles.hasAnyPermissions("system:tenant:visit")).thenReturn(true);
        when(roles.hasRole("super_admin")).thenReturn(true);
    }

    private void assertDenied(MockHttpServletRequest request, LoginUser account) {
        assertEquals(403, assertThrows(ServiceException.class,
                () -> interceptor.preHandle(request, response, this)).getCode());
        assertEquals(1L, TenantContextHolder.getTenantId());
        assertNull(account.getVisitTenantId());
    }

    private static MockHttpServletRequest request(long visitTenant) {
        var request = new MockHttpServletRequest();
        request.addHeader("visit-tenant-id", Long.toString(visitTenant));
        return request;
    }

    private static LoginUser authenticate(UserTypeEnum type, MockHttpServletRequest request) {
        TenantContextHolder.setTenantId(1L);
        var user = new LoginUser().setId(7L).setUserType(type.getValue()).setTenantId(1L);
        SecurityFrameworkUtils.setLoginUser(user, request);
        return user;
    }
}
