-- 私有凭证：不接入通用文件表或公开下载路由。已有 URL 仅保留在原字段。
CREATE TABLE IF NOT EXISTS trade_after_sale_evidence (
  attachment_ref VARCHAR(41) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '售后私有凭证引用标识，不是公开访问地址',
  tenant_id BIGINT NOT NULL COMMENT '凭证所属租户编号',
  user_id BIGINT NOT NULL COMMENT '上传凭证的会员编号',
  order_item_id BIGINT NOT NULL COMMENT '凭证对应的交易订单项编号',
  after_sale_id BIGINT NULL COMMENT '已绑定的售后单编号；草稿为空',
  media_type VARCHAR(16) NOT NULL COMMENT '图片重新编码后的 MIME 类型',
  content MEDIUMBLOB NOT NULL COMMENT '校验并重新编码后的图片二进制内容',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '凭证上传时间',
  expires_at DATETIME NULL COMMENT '未绑定草稿的到期时间；绑定售后单后为空',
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
