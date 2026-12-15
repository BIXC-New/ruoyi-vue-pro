CREATE TABLE IF NOT EXISTS trade_lifecycle_outbox (
  id BIGINT NOT NULL AUTO_INCREMENT,
  tenant_id BIGINT NOT NULL,
  event_type VARCHAR(40) NOT NULL,
  subject_id BIGINT NOT NULL,
  order_id BIGINT NOT NULL,
  order_no VARCHAR(64) NOT NULL,
  after_sale_id BIGINT NULL,
  member_id BIGINT NULL,
  incident_id BIGINT NULL,
  recipient_id BIGINT NOT NULL,
  channel VARCHAR(20) NOT NULL,
  template_code VARCHAR(100) NOT NULL,
  status VARCHAR(16) NOT NULL,
  send_id BIGINT NULL,
  attempts INT NOT NULL DEFAULT 0,
  available_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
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
