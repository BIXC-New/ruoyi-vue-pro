-- Separate administrative upload permission; do not grant it to every role.
-- The appliance imports this file on fresh installations. On existing databases
-- apply it once before rollout; rerunning it leaves the active permission unchanged.
INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, visible, keep_alive, always_show)
SELECT '文件上传', 'infra:file:upload', 3, 2, file_page.id, '', '', b'1', b'1', b'1'
FROM system_menu file_page
JOIN system_menu file_query ON file_query.parent_id = file_page.id
WHERE file_page.deleted = b'0' AND file_query.deleted = b'0'
  AND file_query.permission = 'infra:file:query'
  AND NOT EXISTS (
    SELECT 1 FROM system_menu existing
    WHERE existing.permission = 'infra:file:upload' AND existing.deleted = b'0'
  )
ORDER BY file_page.id
LIMIT 1;
