-- MySQL 8.0+: 先执行并核对本迁移，再启用新管理端与后端。允许重复执行。
-- NULL 明确代表未知归属：公开商品 URL 不变；旧文件不默认分给任一租户，禁止租户列表、导出、删除。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
 AND table_name='infra_file' AND column_name='owner_tenant_id'), 'SELECT 1',
 'ALTER TABLE infra_file ADD COLUMN owner_tenant_id BIGINT NULL DEFAULT NULL COMMENT ''文件的可信租户归属；NULL 为未确认''');
PREPARE file_owner_ddl FROM @ddl; EXECUTE file_owner_ddl; DEALLOCATE PREPARE file_owner_ddl;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE()
 AND table_name='infra_file' AND index_name='idx_infra_file_owner_id'), 'SELECT 1',
 'ALTER TABLE infra_file ADD INDEX idx_infra_file_owner_id(owner_tenant_id,id)');
PREPARE file_owner_ddl FROM @ddl; EXECUTE file_owner_ddl; DEALLOCATE PREPARE file_owner_ddl;

-- 共享配置只属于平台；按菜单的真实 component/permission，而非实例特定菜单编号清理授权。
START TRANSACTION;
UPDATE system_role_menu rm
JOIN system_menu m ON m.id=rm.menu_id
LEFT JOIN system_role r ON r.id=rm.role_id AND r.deleted=b'0'
LEFT JOIN system_tenant t ON t.id=rm.tenant_id AND t.deleted=b'0'
SET rm.deleted=b'1'
WHERE rm.deleted=b'0' AND (m.component='infra/fileConfig/index' OR m.permission LIKE 'infra:file-config:%')
 AND NOT (COALESCE(r.code,'')='super_admin' AND COALESCE(t.package_id,-1)=0);
UPDATE system_tenant_package p
SET p.menu_ids = COALESCE((
 SELECT JSON_ARRAYAGG(e.menu_id)
 FROM JSON_TABLE(IF(JSON_VALID(p.menu_ids),p.menu_ids,'[]'), '$[*]'
       COLUMNS(menu_id BIGINT PATH '$')) e
 WHERE NOT EXISTS(SELECT 1 FROM system_menu m WHERE m.id=e.menu_id
       AND (m.component='infra/fileConfig/index' OR m.permission LIKE 'infra:file-config:%'))
),JSON_ARRAY())
WHERE p.deleted=b'0' AND JSON_VALID(p.menu_ids)
 AND EXISTS(SELECT 1 FROM JSON_TABLE(IF(JSON_VALID(p.menu_ids),p.menu_ids,'[]'), '$[*]'
       COLUMNS(menu_id BIGINT PATH '$')) e JOIN system_menu m ON m.id=e.menu_id
       WHERE m.component='infra/fileConfig/index' OR m.permission LIKE 'infra:file-config:%');
COMMIT;
