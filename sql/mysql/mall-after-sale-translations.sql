-- 已有商城数据库：交易设置中的 App 英文售后原因，键为中文原文。
ALTER TABLE `trade_config`
    ADD COLUMN `after_sale_reason_translations` JSON NULL COMMENT 'App 售后原因多语言内容';
