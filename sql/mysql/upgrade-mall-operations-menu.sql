-- 配置异常订单和低库存菜单。使用项目角色管理分配新菜单及库存流水权限。
START TRANSACTION;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, component, component_name)
SELECT '异常订单', '', 2, 15, order_menu.parent_id, 'order-exception', 'ep:warning',
       'mall/trade/orderException/index', 'TradeOrderException'
FROM system_menu order_menu
WHERE order_menu.component = 'mall/trade/order/index' AND order_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu current_menu
                  WHERE current_menu.component = 'mall/trade/orderException/index' AND current_menu.deleted = 0)
ORDER BY order_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '异常订单查询', 'trade:order-exception:query', 3, 1, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/trade/orderException/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu current_menu
                  WHERE current_menu.permission = 'trade:order-exception:query' AND current_menu.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon, component, component_name)
SELECT '低库存 SKU', '', 2, 15, spu_menu.parent_id, 'low-stock', 'ep:box',
       'mall/product/lowStock/index', 'ProductLowStock'
FROM system_menu spu_menu
WHERE spu_menu.component = 'mall/product/spu/index' AND spu_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu current_menu
                  WHERE current_menu.component = 'mall/product/lowStock/index' AND current_menu.deleted = 0)
ORDER BY spu_menu.id LIMIT 1;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '库存流水查询', 'product:sku:stock-log:query', 3, 1, page_menu.id, '', ''
FROM system_menu page_menu
WHERE page_menu.component = 'mall/product/lowStock/index' AND page_menu.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM system_menu current_menu
                  WHERE current_menu.permission = 'product:sku:stock-log:query' AND current_menu.deleted = 0)
ORDER BY page_menu.id LIMIT 1;

COMMIT;
