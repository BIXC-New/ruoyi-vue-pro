CREATE TABLE IF NOT EXISTS trade_lifecycle_outbox (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '通知任务编号',
  tenant_id BIGINT NOT NULL COMMENT '订单所属租户编号',
  event_type VARCHAR(40) NOT NULL COMMENT '订单、售后或自动发货的业务事件类型',
  subject_id BIGINT NOT NULL COMMENT '事件幂等主体编号：优先取异常记录，其次售后单，最后交易订单',
  order_id BIGINT NOT NULL COMMENT '交易订单编号',
  order_no VARCHAR(64) NOT NULL COMMENT '事件发生时的交易订单号',
  after_sale_id BIGINT NULL COMMENT '关联的售后单编号；非售后事件为空',
  member_id BIGINT NULL COMMENT '订单会员编号，可为空',
  incident_id BIGINT NULL COMMENT '关联的自动发货异常记录编号；非异常事件为空',
  recipient_id BIGINT NOT NULL COMMENT '接收会员或管理员编号；无会员的路由任务取 0',
  channel VARCHAR(20) NOT NULL COMMENT '任务通道：路由拆分、站内信、邮件或短信；投递通道区分会员和管理员',
  template_code VARCHAR(100) NOT NULL COMMENT '投递使用的框架消息模板编码；路由拆分时为空字符串',
  status VARCHAR(16) NOT NULL COMMENT '任务状态，区分待处理、已拆分、送达、已提交、阻塞、失败及结果未知',
  send_id BIGINT NULL COMMENT '框架返回的站内信或发送记录编号；未取得时为空',
  attempts INT NOT NULL DEFAULT 0 COMMENT '本地事务处理失败的累计次数',
  available_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '处于待处理状态时允许下次处理的时间',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '通知任务创建时间',
  PRIMARY KEY(id),
  UNIQUE KEY uk_trade_lifecycle_delivery(tenant_id,event_type,subject_id,recipient_id,channel),
  KEY idx_trade_lifecycle_pending(status,available_at,id)
) ENGINE=InnoDB;

INSERT INTO system_notify_template (name,code,nickname,content,type,params,status)
SELECT src.name,src.code,'暮雪商城',src.content,1,'["orderNo"]',0
FROM (
  SELECT '订单已创建' name,'trade_lifecycle_order_created_buyer' code,'订单 {orderNo} 已创建，请在订单页查看。' content
  UNION ALL SELECT '付款成功','trade_lifecycle_order_paid_buyer','订单 {orderNo} 已付款，请在订单页查看进度。'
  UNION ALL SELECT '订单发货','trade_lifecycle_order_shipped_buyer','订单 {orderNo} 已发货，请在订单页查看物流。'
  UNION ALL SELECT '售后申请','trade_lifecycle_after_sale_created_buyer','订单 {orderNo} 的售后申请已提交。'
  UNION ALL SELECT '退款待处理','trade_lifecycle_after_sale_wait_refund_buyer','订单 {orderNo} 的退款已进入待处理阶段，尚未退款到账。'
  UNION ALL SELECT '退款完成','trade_lifecycle_after_sale_refunded_buyer','订单 {orderNo} 的退款已完成，请在售后页查看详情。'
  UNION ALL SELECT '订单付款成功','trade_lifecycle_order_paid_admin','订单 {orderNo} 已付款，请按履约方式和订单状态处理。'
  UNION ALL SELECT '新售后待审核','trade_lifecycle_after_sale_created_admin','订单 {orderNo} 有新的售后申请，请审核。'
  UNION ALL SELECT '售后待退款','trade_lifecycle_after_sale_wait_refund_admin','订单 {orderNo} 有售后待退款，请处理。'
  UNION ALL SELECT '自动寄件异常','trade_lifecycle_auto_delivery_failed_admin','订单 {orderNo} 自动寄件失败或需人工核对，请查看自动寄件日志。'
) src
WHERE NOT EXISTS (SELECT 1 FROM system_notify_template t WHERE t.code=src.code AND t.deleted=b'0');
