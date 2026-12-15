-- 多应用装修菜单。仅登记菜单与权限，不自动分配给任何角色或租户套餐。
-- 存量装修入口保留。运行后请按需在租户套餐和角色中配置这三项菜单。
START TRANSACTION;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, component, component_name)
SELECT '应用管理', '', 2, 21, source_menu.id, 'mall-app', 'ep:grid', 'mall/promotion/mallApp/index', 'MallApplication'
FROM system_menu source_menu
WHERE source_menu.type = 1 AND source_menu.path = 'promotion' AND source_menu.deleted = 0
  AND EXISTS (SELECT 1 FROM system_menu existing_diy
              WHERE existing_diy.parent_id = source_menu.id AND existing_diy.component = 'mall/promotion/diy/template/index'
                AND existing_diy.deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.component = 'mall/promotion/mallApp/index' AND existing.deleted = 0)
ORDER BY source_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '应用查询', 'promotion:mall-app:query', 3, 1, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/promotion/mallApp/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.permission = 'promotion:mall-app:query' AND existing.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '应用创建', 'promotion:mall-app:create', 3, 2, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/promotion/mallApp/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.permission = 'promotion:mall-app:create' AND existing.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '应用更新', 'promotion:mall-app:update', 3, 3, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/promotion/mallApp/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.permission = 'promotion:mall-app:update' AND existing.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, component, component_name)
SELECT '应用装修', '', 2, 22, source_menu.id, 'mall-app-decoration', 'ep:brush', 'mall/promotion/mallApp/decoration/index', 'MallApplicationDecoration'
FROM system_menu source_menu
WHERE source_menu.type = 1 AND source_menu.path = 'promotion' AND source_menu.deleted = 0
  AND EXISTS (SELECT 1 FROM system_menu existing_diy
              WHERE existing_diy.parent_id = source_menu.id AND existing_diy.component = 'mall/promotion/diy/template/index'
                AND existing_diy.deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.component = 'mall/promotion/mallApp/decoration/index' AND existing.deleted = 0)
ORDER BY source_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '应用装修发布', 'promotion:mall-app:publish', 3, 1, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/promotion/mallApp/decoration/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.permission = 'promotion:mall-app:publish' AND existing.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, component, component_name)
SELECT '页面装修', '', 2, 23, source_menu.id, 'mall-app-page', 'ep:document', 'mall/promotion/mallApp/page/index', 'MallApplicationPage'
FROM system_menu source_menu
WHERE source_menu.type = 1 AND source_menu.path = 'promotion' AND source_menu.deleted = 0
  AND EXISTS (SELECT 1 FROM system_menu existing_diy
              WHERE existing_diy.parent_id = source_menu.id AND existing_diy.component = 'mall/promotion/diy/template/index'
                AND existing_diy.deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.component = 'mall/promotion/mallApp/page/index' AND existing.deleted = 0)
ORDER BY source_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '页面查询', 'promotion:mall-app-page:query', 3, 1, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/promotion/mallApp/page/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.permission = 'promotion:mall-app-page:query' AND existing.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '页面创建', 'promotion:mall-app-page:create', 3, 2, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/promotion/mallApp/page/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.permission = 'promotion:mall-app-page:create' AND existing.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '页面更新', 'promotion:mall-app-page:update', 3, 3, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/promotion/mallApp/page/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.permission = 'promotion:mall-app-page:update' AND existing.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '页面发布', 'promotion:mall-app-page:publish', 3, 4, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/promotion/mallApp/page/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu existing
                  WHERE existing.permission = 'promotion:mall-app-page:publish' AND existing.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

COMMIT;
