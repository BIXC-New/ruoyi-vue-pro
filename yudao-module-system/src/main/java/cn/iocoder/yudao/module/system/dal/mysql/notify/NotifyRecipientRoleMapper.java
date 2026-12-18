package cn.iocoder.yudao.module.system.dal.mysql.notify;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Set;

/**
 * 站内信接收角色与有效管理员查询 Mapper。
 */
@Repository
@RequiredArgsConstructor
public class NotifyRecipientRoleMapper {

    private final JdbcTemplate jdbcTemplate;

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

    public List<Long> selectRoleIds(long tenantId, Long templateId) {
        return jdbcTemplate.queryForList(ROLE_IDS, Long.class, tenantId, templateId);
    }

    public List<RoleRow> selectActiveRoles(long tenantId) {
        return jdbcTemplate.query(ACTIVE_ROLES,
                (rs, n) -> new RoleRow(rs.getLong("id"), rs.getString("name")), tenantId);
    }

    public List<Long> lockTemplate(Long templateId) {
        return jdbcTemplate.queryForList("""
                SELECT id FROM system_notify_template WHERE id = ? AND deleted = FALSE FOR UPDATE
                """, Long.class, templateId);
    }

    public List<Long> selectActiveRole(long tenantId, Long roleId) {
        return jdbcTemplate.queryForList("""
                SELECT id FROM system_role WHERE tenant_id = ? AND id = ?
                AND status = 0 AND deleted = FALSE
                """, Long.class, tenantId, roleId);
    }

    public void deleteRoles(long tenantId, Long templateId) {
        jdbcTemplate.update("DELETE FROM system_notify_template_role WHERE tenant_id = ? AND template_id = ?",
                tenantId, templateId);
    }

    public void insertRoles(long tenantId, Long templateId, Set<Long> roleIds) {
        jdbcTemplate.batchUpdate("""
                INSERT INTO system_notify_template_role (tenant_id, template_id, role_id) VALUES (?, ?, ?)
                """, roleIds.stream().map(roleId -> new Object[]{tenantId, templateId, roleId}).toList());
    }

    public List<Long> selectAdminIdsByCode(long tenantId, String templateCode) {
        return jdbcTemplate.queryForList("SELECT DISTINCT u.id " + ADMIN_FOR_TENANT + """
                AND tr.template_id IN (
                    SELECT id FROM system_notify_template WHERE code = ? AND status = 0 AND deleted = FALSE
                )
                ORDER BY u.id
                """, Long.class, tenantId, templateCode);
    }

    public List<Long> selectAdminIdsByTemplate(long tenantId, Long templateId) {
        return jdbcTemplate.queryForList("SELECT DISTINCT u.id " + ADMIN_FOR_TEMPLATE + " ORDER BY u.id",
                Long.class, tenantId, templateId);
    }

    public Long countAllowedAdmins(long tenantId, Long templateId, Long userId) {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM system_users target
                WHERE target.tenant_id = ? AND target.id = ?
                AND target.status = 0 AND target.deleted = FALSE
                AND (NOT EXISTS (
                    SELECT 1 FROM system_notify_template_role cfg WHERE cfg.tenant_id = ? AND cfg.template_id = ?
                ) OR EXISTS (SELECT 1
                """ + ADMIN_FOR_TEMPLATE + " AND u.id = target.id))",
                Long.class, tenantId, userId, tenantId, templateId, tenantId, templateId);
    }

    public List<Long> selectAnyConfiguredRole(Long templateId) {
        return jdbcTemplate.queryForList("""
                SELECT role_id FROM system_notify_template_role WHERE template_id = ? LIMIT 1
                """, Long.class, templateId);
    }

    public record RoleRow(Long id, String name) {
    }

}
