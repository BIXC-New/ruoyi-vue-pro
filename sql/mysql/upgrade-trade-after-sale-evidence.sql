-- 私有凭证：不接入通用文件表或公开下载路由。已有 URL 仅保留在原字段。
CREATE TABLE IF NOT EXISTS trade_after_sale_evidence (
  attachment_ref VARCHAR(41) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  tenant_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  order_item_id BIGINT NOT NULL,
  after_sale_id BIGINT NULL,
  media_type VARCHAR(16) NOT NULL,
  content MEDIUMBLOB NOT NULL,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  expires_at DATETIME NULL,
  PRIMARY KEY (attachment_ref),
  KEY idx_evidence_owner (tenant_id, user_id, after_sale_id, expires_at),
  KEY idx_evidence_expiry (tenant_id, after_sale_id, expires_at)
) ENGINE=InnoDB COMMENT='售后私有图片：未绑定草稿24小时失效';

-- 9 个引用序列化为 JSON 超过 255 字符。仅扩容，不覆盖已有更宽字段或历史内容。
SET @evidence_ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'trade_after_sale' AND column_name = 'apply_pic_urls'
    AND data_type = 'varchar' AND character_maximum_length < 512
), 'ALTER TABLE trade_after_sale MODIFY COLUMN apply_pic_urls VARCHAR(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL COMMENT ''售后凭证引用或历史地址''', 'SELECT 1');
PREPARE evidence_stmt FROM @evidence_ddl;
EXECUTE evidence_stmt;
DEALLOCATE PREPARE evidence_stmt;
