-- Per-tenant role recipients; the template definition itself is global.
CREATE TABLE IF NOT EXISTS `system_notify_template_role` (
  `tenant_id` bigint NOT NULL,
  `template_id` bigint NOT NULL,
  `role_id` bigint NOT NULL,
  PRIMARY KEY (`tenant_id`, `template_id`, `role_id`),
  KEY `idx_notify_role_template` (`template_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内信模板租户接收角色';
