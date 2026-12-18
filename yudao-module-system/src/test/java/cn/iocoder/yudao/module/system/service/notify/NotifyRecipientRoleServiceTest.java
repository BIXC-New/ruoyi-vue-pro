package cn.iocoder.yudao.module.system.service.notify;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.controller.admin.notify.NotifyTemplateController;
import cn.iocoder.yudao.module.system.controller.admin.notify.vo.template.NotifyTemplateSendReqVO;
import cn.iocoder.yudao.module.system.dal.dataobject.notify.NotifyTemplateDO;
import cn.iocoder.yudao.module.system.dal.mysql.notify.NotifyRecipientRoleMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;
import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.system.enums.ErrorCodeConstants.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class NotifyRecipientRoleServiceTest {
    private final NotifyRecipientRoleService service = new NotifyRecipientRoleService();
    private EmbeddedDatabase db;
    private JdbcTemplate jdbc;

    @BeforeEach
    void init() {
        db = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.H2).build();
        jdbc = new JdbcTemplate(db);
        jdbc.execute("CREATE TABLE system_notify_template (id bigint primary key, code varchar(64), status int, deleted boolean)");
        jdbc.execute("""
                CREATE TABLE system_notify_template_role (tenant_id bigint, template_id bigint, role_id bigint,
                primary key (tenant_id, template_id, role_id))
                """);
        jdbc.execute("""
                CREATE TABLE system_role (id bigint primary key, tenant_id bigint, name varchar(20),
                sort int, status int, deleted boolean)
                """);
        jdbc.execute("CREATE TABLE system_user_role (tenant_id bigint, user_id bigint, role_id bigint, deleted boolean)");
        jdbc.execute("CREATE TABLE system_users (id bigint primary key, tenant_id bigint, status int, deleted boolean)");
        jdbc.update("INSERT INTO system_notify_template VALUES (100, 'order-placed', 0, FALSE)");
        jdbc.update("""
                INSERT INTO system_role VALUES (10, 1, 'OPS', 1, 0, FALSE), (11, 1, 'SUPPORT', 2, 0, FALSE),
                (12, 1, 'DISABLED', 3, 1, FALSE), (20, 2, 'OPS', 1, 0, FALSE)
                """);
        jdbc.update("""
                INSERT INTO system_users VALUES (1, 1, 0, FALSE), (2, 1, 0, FALSE),
                (3, 1, 1, FALSE), (4, 1, 0, TRUE), (5, 2, 0, FALSE), (6, 1, 0, FALSE)
                """);
        jdbc.update("""
                INSERT INTO system_user_role VALUES (1, 1, 10, FALSE), (1, 1, 11, FALSE), (1, 2, 11, FALSE),
                (1, 3, 10, FALSE), (1, 4, 10, FALSE), (1, 5, 10, FALSE), (1, 6, 10, TRUE),
                (2, 6, 10, FALSE), (2, 5, 20, FALSE)
                """);
        NotifyTemplateService templates = mock(NotifyTemplateService.class);
        NotifyTemplateDO template = NotifyTemplateDO.builder().id(100L).status(0).build();
        when(templates.getNotifyTemplate(100L)).thenReturn(template);
        ReflectionTestUtils.setField(service, "recipientMapper", new NotifyRecipientRoleMapper(jdbc));
        ReflectionTestUtils.setField(service, "notifyTemplateService", templates);
        TenantContextHolder.setTenantId(1L);
    }

    @AfterEach
    void cleanUp() {
        TenantContextHolder.clear();
        db.shutdown();
    }

    @Test
    void resolvesUnionOfActiveRolesAndAccountsWithoutCrossTenantOrDeletedMembership() {
        service.updateRoleIds(100L, Set.of(10L, 11L));
        assertEquals(List.of(1L, 2L), service.getAdminRecipientIds("order-placed"));
        assertEquals(List.of(10L, 11L), service.getRoleIds(100L));
        service.checkAdminAllowed(100L, 1L);
        for (long disallowedUserId : List.of(3L, 4L, 5L, 6L)) {
            assertServiceException(() -> service.checkAdminAllowed(100L, disallowedUserId),
                    NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);
        }
        assertServiceException(() -> service.checkManualMemberAllowed(100L), NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);

        TenantContextHolder.setTenantId(2L);
        assertEquals(List.of(), service.getRoleIds(100L));
        service.updateRoleIds(100L, Set.of(20L));
        assertEquals(List.of(5L), service.getAdminRecipientIds("order-placed"));
        TenantContextHolder.setTenantId(1L);
        assertEquals(List.of(1L, 2L), service.getAdminRecipientIds("order-placed"));
    }

    @Test
    void rejectsInactiveOrForeignRolesAndRetainsCurrentConfiguration() {
        service.updateRoleIds(100L, Set.of(10L));
        for (long disallowedRoleId : List.of(12L, 20L, 90L)) {
            assertServiceException(() -> service.updateRoleIds(100L, Set.of(10L, disallowedRoleId)),
                    NOTIFY_TEMPLATE_RECIPIENT_ROLE_INVALID);
        }
        assertEquals(List.of(10L), service.getRoleIds(100L));
        assertEquals(List.of(10L, 11L), service.getRoleOptions().stream()
                .map(NotifyRecipientRoleService.RoleOption::id).toList());
        jdbc.update("UPDATE system_role SET status = 1 WHERE id = 10");
        assertEquals(List.of(), service.getAdminRecipientIds("order-placed"));
        assertServiceException(() -> service.checkAdminAllowed(100L, 1L), NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);
    }

    @Test
    void protectsMutationAndSendingAndRejectsUnknownManualRecipientType() throws Exception {
        assertEquals("@notifyRecipientScope.isOwnTenant() and @ss.hasPermission('system:notify-template:recipient-update')", NotifyTemplateController.class
                .getMethod("updateRecipientRoles", NotifyTemplateController.RecipientRoleUpdate.class)
                .getAnnotation(PreAuthorize.class).value());
        assertEquals("@notifyRecipientScope.isOwnTenant() and @ss.hasPermission('system:notify-template:send-notify')", NotifyTemplateController.class
                .getMethod("sendToRoles", NotifyTemplateController.SendToRoles.class)
                .getAnnotation(PreAuthorize.class).value());
        NotifyTemplateSendReqVO req = new NotifyTemplateSendReqVO();
        req.setUserType(999);
        assertServiceException(() -> new NotifyTemplateController().sendNotify(req), BAD_REQUEST);
    }

    @Test
    void unconfiguredAllowsLegacySingleButNeverBroadcasts() {
        assertEquals(List.of(), service.getAdminRecipientIds("order-placed"));
        service.checkAdminAllowed(100L, 1L);
        service.checkManualMemberAllowed(100L);
        assertServiceException(() -> service.checkAdminAllowed(100L, 5L), NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);
        service.updateRoleIds(100L, Set.of(10L));
        jdbc.update("UPDATE system_notify_template SET status = 1 WHERE id = 100");
        assertEquals(List.of(), service.getAdminRecipientIds("order-placed"));
        service.updateRoleIds(100L, Set.of());
        assertEquals(List.of(), service.getAdminRecipientIds("order-placed"));
        TenantContextHolder.clear();
        assertEquals(List.of(), service.getAdminRecipientIds("order-placed"));
    }
}
