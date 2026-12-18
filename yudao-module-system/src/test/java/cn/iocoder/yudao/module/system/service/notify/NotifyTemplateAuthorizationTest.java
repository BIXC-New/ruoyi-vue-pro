package cn.iocoder.yudao.module.system.service.notify;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.controller.admin.notify.NotifyTemplateController;
import cn.iocoder.yudao.module.system.controller.admin.notify.vo.template.NotifyTemplateSaveReqVO;
import cn.iocoder.yudao.module.system.dal.mysql.notify.NotifyRecipientRoleMapper;
import cn.iocoder.yudao.module.system.service.permission.PlatformAdminGuard;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotifyTemplateAuthorizationTest {
    @Configuration(proxyBeanMethods = false)
    @EnableMethodSecurity
    static class SecuredTemplate {

        @Bean
        NotifyTemplateController controller() {
            return new NotifyTemplateController();
        }

        @Bean
        NotifyTemplateService templates() {
            return mock(NotifyTemplateService.class);
        }

        @Bean
        NotifySendService sender() {
            return mock(NotifySendService.class);
        }

        @Bean
        NotifyRecipientRoleMapper notifyRecipientRoleMapper() {
            return mock(NotifyRecipientRoleMapper.class);
        }

        @Bean
        NotifyRecipientRoleService recipients() {
            return mock(NotifyRecipientRoleService.class);
        }

        @Bean
        PlatformAdminGuard platformAdminGuard() {
            return mock(PlatformAdminGuard.class);
        }

        @Bean
        NotifyRecipientScope notifyRecipientScope() {
            return new NotifyRecipientScope(true);
        }

        @Bean
        SecurityFrameworkService ss() {
            return mock(SecurityFrameworkService.class);
        }
    }

    private AnnotationConfigApplicationContext ctx;
    private NotifyTemplateController controller;
    private SecurityFrameworkService permissions;
    private final NotifyTemplateController.RecipientRoleUpdate roles =
            new NotifyTemplateController.RecipientRoleUpdate(80L, Set.of(21L));

    @BeforeEach
    void open() {
        ctx = new AnnotationConfigApplicationContext(SecuredTemplate.class);
        permissions = ctx.getBean(SecurityFrameworkService.class);
        controller = ctx.getBean(NotifyTemplateController.class);
        TenantContextHolder.setTenantId(2L);
        login(2L, null, UserTypeEnum.ADMIN);
    }

    @AfterEach
    void close() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
        if (ctx != null) {
            ctx.close();
        }
    }

    private void login(Long tenantId, Long visited, UserTypeEnum type) {
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(12L).setTenantId(tenantId)
                .setVisitTenantId(visited).setUserType(type.getValue()), new MockHttpServletRequest());
    }

    @Test
    void tenantManagerCanSaveOnlyRecipientsEvenWithAnOldGlobalMenu() {
        when(permissions.hasPermission("system:notify-template:recipient-update")).thenReturn(true);
        when(permissions.hasPermission("system:notify-template:update")).thenReturn(true);
        assertTrue(controller.updateRecipientRoles(roles).getData());
        verify(ctx.getBean(NotifyRecipientRoleService.class)).updateRoleIds(80L, Set.of(21L));
        assertThrows(AccessDeniedException.class, () -> controller.updateNotifyTemplate(new NotifyTemplateSaveReqVO()));
        verifyNoInteractions(ctx.getBean(NotifyTemplateService.class));
    }

    @Test
    void oldGlobalEditGrantAloneDoesNotGrantRoleMaintenance() {
        when(permissions.hasPermission("system:notify-template:update")).thenReturn(true);
        assertThrows(AccessDeniedException.class, () -> controller.updateRecipientRoles(roles));
        when(ctx.getBean(PlatformAdminGuard.class).isPlatformAdmin()).thenReturn(true);
        var save = new NotifyTemplateSaveReqVO();
        assertTrue(controller.updateNotifyTemplate(save).getData());
        verify(ctx.getBean(NotifyTemplateService.class)).updateNotifyTemplate(save);
        verifyNoInteractions(ctx.getBean(NotifyRecipientRoleService.class));
    }

    @Test
    void visitingAnotherTenantOrIgnoringScopeCannotEditRecipientRoles() {
        when(permissions.hasPermission("system:notify-template:recipient-update")).thenReturn(true);
        login(1L, 2L, UserTypeEnum.ADMIN);
        assertThrows(AccessDeniedException.class, () -> controller.updateRecipientRoles(roles));
        login(2L, null, UserTypeEnum.ADMIN);
        TenantContextHolder.setIgnore(true);
        assertThrows(AccessDeniedException.class, () -> controller.updateRecipientRoles(roles));
        TenantContextHolder.setIgnore(false);
        login(2L, null, UserTypeEnum.MEMBER);
        assertThrows(AccessDeniedException.class, () -> controller.updateRecipientRoles(roles));
        verifyNoInteractions(ctx.getBean(NotifyRecipientRoleService.class));
    }

    @Test
    void legacySingleTenantMaySendButCannotInventTenantRoleMappings() {
        TenantContextHolder.clear();
        login(null, null, UserTypeEnum.ADMIN);
        var single = new NotifyRecipientScope(false);
        assertFalse(single.isOwnTenant());
        assertTrue(single.maySend());
        assertFalse(new NotifyRecipientScope(true).maySend());
    }
}
