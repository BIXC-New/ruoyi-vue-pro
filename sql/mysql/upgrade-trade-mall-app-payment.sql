CREATE TABLE IF NOT EXISTS trade_mall_app_pay_binding (
  tenant_id bigint NOT NULL,
  mall_app_id bigint NOT NULL,
  pay_app_id bigint NOT NULL,
  channel_id bigint NOT NULL,
  PRIMARY KEY (tenant_id, mall_app_id)
);

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='pay_order' AND column_name='mall_app_id'),
  'SELECT 1', 'ALTER TABLE pay_order ADD COLUMN mall_app_id bigint NULL');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='pay_order' AND column_name='mall_channel_id'),
  'SELECT 1', 'ALTER TABLE pay_order ADD COLUMN mall_channel_id bigint NULL');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='pay_order' AND column_name='mall_refund_notify_url'),
  'SELECT 1', 'ALTER TABLE pay_order ADD COLUMN mall_refund_notify_url varchar(1024) NULL');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;

UPDATE system_menu SET name='商城应用' WHERE component='mall/promotion/mallApp/index' AND name='应用管理' AND deleted=0;
UPDATE system_menu SET name='支付应用' WHERE component='pay/app/index' AND name='应用信息' AND deleted=0;
