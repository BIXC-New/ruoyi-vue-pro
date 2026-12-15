package cn.iocoder.yudao.module.system.service.notify;

import cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import jakarta.annotation.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.system.enums.ErrorCodeConstants.*;

@Service
public class NotifyRecipientRoleService {

    private static final String ROLE_IDS = """
            SELECT role_id FROM system_notify_template_role
            WHERE tenant_id = ? AND template_id = ?
            ORDER BY role_id
            """;
    private static final String ACTIVE_ROLES = """
            SELECT id, name FROM system_role
            WHERE tenant_id = ? AND status = 0 AND deleted = FALSE
            ORDER BY sort, id
            """;
    private static final String ADMIN_FOR_TENANT = """
            FROM system_notify_template_role tr
            JOIN system_role r ON r.id = tr.role_id AND r.tenant_id = tr.tenant_id
                AND r.status = 0 AND r.deleted = FALSE
            JOIN system_user_role ur ON ur.role_id = r.id AND ur.tenant_id = tr.tenant_id
                AND ur.deleted = FALSE
            JOIN system_users u ON u.id = ur.user_id AND u.tenant_id = tr.tenant_id
                AND u.status = 0 AND u.deleted = FALSE
            WHERE tr.tenant_id = ?
            """;
    private static final String ADMIN_FOR_TEMPLATE = ADMIN_FOR_TENANT + " AND tr.template_id = ? ";

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private NotifyTemplateService notifyTemplateService;

    public List<Long> getRoleIds(Long templateId) {
        long tenantId = requiredTenant();
        if (notifyTemplateService.getNotifyTemplate(templateId) == null) {
            throw exception(NOTIFY_TEMPLATE_NOT_EXISTS);
        }
        return jdbcTemplate.queryForList(ROLE_IDS, Long.class, tenantId, templateId);
    }

    public List<RoleOption> getRoleOptions() {
        return jdbcTemplate.query(ACTIVE_ROLES, (rs, n) ->
                new RoleOption(rs.getLong("id"), rs.getString("name")), requiredTenant());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateRoleIds(Long templateId, Set<Long> roleIds) {
        long tenantId = requiredTenant();
        // Serialize replacements (including first-time configuration) against the template row.
        if (jdbcTemplate.queryForList("""
                SELECT id FROM system_notify_template WHERE id = ? AND deleted = FALSE FOR UPDATE
                """, Long.class, templateId).isEmpty()) {
            throw exception(NOTIFY_TEMPLATE_NOT_EXISTS);
        }
        for (Long roleId : roleIds) {
            if (jdbcTemplate.queryForList("""
                    SELECT id FROM system_role WHERE tenant_id = ? AND id = ?
                    AND status = 0 AND deleted = FALSE
                    """, Long.class, tenantId, roleId).isEmpty()) {
                throw exception(NOTIFY_TEMPLATE_RECIPIENT_ROLE_INVALID);
            }
        }
        jdbcTemplate.update("DELETE FROM system_notify_template_role WHERE tenant_id = ? AND template_id = ?",
                tenantId, templateId);
        jdbcTemplate.batchUpdate("""
                INSERT INTO system_notify_template_role (tenant_id, template_id, role_id) VALUES (?, ?, ?)
                """, roleIds.stream().map(roleId -> new Object[]{tenantId, templateId, roleId}).toList());
    }

    public List<Long> getAdminRecipientIds(String templateCode) {
        if (TenantContextHolder.getTenantId() == null || TenantContextHolder.isIgnore()) {
            return List.of();
        }
        return jdbcTemplate.queryForList("SELECT DISTINCT u.id " + ADMIN_FOR_TENANT + """
                AND tr.template_id IN (
                    SELECT id FROM system_notify_template WHERE code = ? AND status = 0 AND deleted = FALSE
                )
                ORDER BY u.id
                """, Long.class, requiredTenant(), templateCode);
    }

    public List<Long> getAdminRecipientIds(Long templateId) {
        return jdbcTemplate.queryForList("SELECT DISTINCT u.id " + ADMIN_FOR_TEMPLATE + " ORDER BY u.id",
                Long.class, requiredTenant(), templateId);
    }

    public void checkManualMemberAllowed(Long templateId) {
        if (allowSingleTenantLegacySend(templateId)) {
            return;
        }
        if (!jdbcTemplate.queryForList(ROLE_IDS, Long.class, requiredTenant(), templateId).isEmpty()) {
            throw exception(NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);
        }
    }

    public void checkAdminAllowed(Long templateId, Long userId) {
        if (allowSingleTenantLegacySend(templateId)) {
            return;
        }
        long tenantId = requiredTenant();
        Long allowed = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM system_users target
                WHERE target.tenant_id = ? AND target.id = ?
                AND target.status = 0 AND target.deleted = FALSE
                AND (NOT EXISTS (
                    SELECT 1 FROM system_notify_template_role cfg WHERE cfg.tenant_id = ? AND cfg.template_id = ?
                ) OR EXISTS (SELECT 1
                """ + ADMIN_FOR_TEMPLATE + " AND u.id = target.id))",
                Long.class, tenantId, userId, tenantId, templateId, tenantId, templateId);
        if (allowed == null || allowed == 0) {
            throw exception(NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);
        }
    }

    private boolean allowSingleTenantLegacySend(Long templateId) {
        if (TenantContextHolder.getTenantId() != null || TenantContextHolder.isIgnore() || TenantUtils.isTenantEnable()) {
            return false;
        }
        // Legacy installations may disable tenancy entirely. Never guess a tenant or bypass an existing config.
        if (!jdbcTemplate.queryForList("""
                SELECT role_id FROM system_notify_template_role WHERE template_id = ? LIMIT 1
                """, Long.class, templateId).isEmpty()) {
            throw exception(NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);
        }
        return true;
    }

    private static long requiredTenant() {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || TenantContextHolder.isIgnore()) {
            throw exception(GlobalErrorCodeConstants.FORBIDDEN);
        }
        return tenantId;
    }

    public record RoleOption(Long id, String name) {}
}
