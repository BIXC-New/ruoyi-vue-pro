-- 仅已有测试库或开发库需要；新库的主初始化 SQL 已包含此字段。
SET @ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'trade_order_item' AND column_name = 'delivery_excluded'
), 'SELECT 1', 'ALTER TABLE trade_order_item ADD COLUMN delivery_excluded BIT(1) NOT NULL DEFAULT 0 COMMENT ''是否已取消此订单项的人工发货履约；取消的商品不计入包裹''');
PREPARE trade_delivery_stmt FROM @ddl;
EXECUTE trade_delivery_stmt;
DEALLOCATE PREPARE trade_delivery_stmt;
