-- 新库和存量库均在 trade_after_sale 建表后执行；NULL 表示历史未分级，不自动回补。
SET @ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'trade_after_sale' AND column_name = 'qualified_count'
), 'SELECT 1', 'ALTER TABLE trade_after_sale ADD COLUMN qualified_count INT UNSIGNED NULL COMMENT ''本店仓库验收合格的退货件数；NULL 表示未登记''');
PREPARE trade_inspection_stmt FROM @ddl;
EXECUTE trade_inspection_stmt;
DEALLOCATE PREPARE trade_inspection_stmt;
