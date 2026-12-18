-- Idempotent. Preserve existing recipient mappings and never grant a new capability to a role.
-- Operators must explicitly grant the tenant package/button to tenant-specific recipient managers.
INSERT INTO system_menu (name, permission, type, sort, parent_id)
SELECT '配置接收角色', 'system:notify-template:recipient-update', 3, 6, query_menu.parent_id
FROM system_menu query_menu
WHERE query_menu.permission = 'system:notify-template:query' AND query_menu.deleted = b'0'
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.permission = 'system:notify-template:recipient-update' AND existing.deleted = b'0')
ORDER BY query_menu.id LIMIT 1;
