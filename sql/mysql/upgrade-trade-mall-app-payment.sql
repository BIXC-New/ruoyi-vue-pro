CREATE TABLE IF NOT EXISTS trade_mall_app_pay_binding (
  tenant_id bigint NOT NULL COMMENT '商城应用与支付应用所属租户编号',
  mall_app_id bigint NOT NULL COMMENT '商城应用编号',
  pay_app_id bigint NOT NULL COMMENT '绑定的支付应用编号',
  channel_id bigint NOT NULL COMMENT '绑定的支付渠道编号',
  PRIMARY KEY (tenant_id, mall_app_id)
);

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='pay_order' AND column_name='mall_app_id'),
  'SELECT 1', 'ALTER TABLE pay_order ADD COLUMN mall_app_id bigint NULL COMMENT ''下单时关联的商城应用编号；旧入口可为空''');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='pay_order' AND column_name='mall_channel_id'),
  'SELECT 1', 'ALTER TABLE pay_order ADD COLUMN mall_channel_id bigint NULL COMMENT ''下单时绑定的支付渠道编号；旧入口可为空''');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='pay_order' AND column_name='mall_refund_notify_url'),
  'SELECT 1', 'ALTER TABLE pay_order ADD COLUMN mall_refund_notify_url varchar(1024) NULL COMMENT ''下单时确定的商城退款业务通知地址；旧入口可为空''');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;

UPDATE system_menu SET name='商城应用' WHERE component='mall/promotion/mallApp/index' AND name='应用管理' AND deleted=0;
UPDATE system_menu SET name='支付应用' WHERE component='pay/app/index' AND name='应用信息' AND deleted=0;
