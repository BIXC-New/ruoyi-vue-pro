package cn.iocoder.yudao.module.system.controller.admin.permission;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.system.controller.admin.permission.vo.permission.PermissionAssignUserRoleReqVO;
import cn.iocoder.yudao.module.system.service.permission.PermissionService;
import cn.iocoder.yudao.module.system.service.permission.RoleService;
import cn.iocoder.yudao.module.system.service.user.AdminUserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PermissionControllerRoleBoundaryTest {

    @Mock
    private PermissionService permissionService;
    @Mock
    private RoleService roleService;
    @Mock
    private AdminUserService userService;
    @InjectMocks
    private PermissionController controller;

    @Test
    void delegatedOperatorCannotAddSuperAdmin() {
        when(roleService.hasAnySuperAdmin(Set.of(9L))).thenReturn(true);

        ServiceException failure = assertThrows(ServiceException.class,
                () -> controller.assignUserRole(request(Set.of(9L))));
        assertEquals(FORBIDDEN.getCode(), failure.getCode());
        verify(permissionService, never()).assignUserRole(anyLong(), anySet());
    }

    @Test
    void delegatedOperatorCannotRemoveExistingSuperAdmin() {
        when(permissionService.getUserRoleIdListByUserId(42L)).thenReturn(Set.of(9L));
        when(roleService.hasAnySuperAdmin(Set.of())).thenReturn(false);
        when(roleService.hasAnySuperAdmin(Set.of(9L))).thenReturn(true);

        assertThrows(ServiceException.class, () -> controller.assignUserRole(request(Set.of())));
        verify(permissionService, never()).assignUserRole(anyLong(), anySet());
    }

    @Test
    void delegatedOperatorCanAssignOrdinaryValidatedRole() {
        controller.assignUserRole(request(Set.of(2L)));

        verify(userService).validateUser(42L);
        verify(roleService).validateRoleList(Set.of(2L));
        verify(permissionService).assignUserRole(42L, Set.of(2L));
    }

    private static PermissionAssignUserRoleReqVO request(Set<Long> roleIds) {
        PermissionAssignUserRoleReqVO request = new PermissionAssignUserRoleReqVO();
        request.setUserId(42L);
        request.setRoleIds(roleIds);
        return request;
    }
}
