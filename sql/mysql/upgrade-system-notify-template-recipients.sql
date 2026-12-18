-- 模板定义全局共享，各租户独立配置接收通知的角色。
CREATE TABLE IF NOT EXISTS `system_notify_template_role` (
  `tenant_id` bigint NOT NULL COMMENT '配置接收角色的租户编号',
  `template_id` bigint NOT NULL COMMENT '站内信模板编号',
  `role_id` bigint NOT NULL COMMENT '本租户接收该模板通知的角色编号',
  PRIMARY KEY (`tenant_id`, `template_id`, `role_id`),
  KEY `idx_notify_role_template` (`template_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内信模板租户接收角色';
