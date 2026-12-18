-- 统一系统管理中的菜单名称。只更新原版名称，保留自定义标签、菜单 ID、父级、路由、角色及租户套餐。
START TRANSACTION;

UPDATE system_menu
SET name = '应用发布'
WHERE deleted = b'0' AND type = 2
  AND component = 'mall/promotion/mallApp/decoration/index'
  AND component_name = 'MallApplicationDecoration' AND name = '应用装修';

UPDATE system_menu
SET name = '页面素材'
WHERE deleted = b'0' AND type = 2
  AND component = 'mall/promotion/diy/page/index'
  AND component_name = 'DiyPage' AND name = '装修页面';

UPDATE system_menu
SET name = '独立页面'
WHERE deleted = b'0' AND type = 2
  AND component = 'mall/promotion/mallApp/page/index'
  AND component_name = 'MallApplicationPage' AND name = '页面装修';

COMMIT;
