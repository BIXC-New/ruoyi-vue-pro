-- 现有商城库：01–23 号脚本已执行后再运行。只补缺失的字段注释，保留非空的自定义说明。
-- MySQL 的 MODIFY COLUMN 要求重述列定义：从当前库读取类型、排序规则、默认值及额外属性，
-- 不拿建库时的宽度或库级排序规则覆盖存量定义。遇到不支持的列定义，在任何 ALTER 前报错。
-- 只使用连接级临时表，不读写业务行，不需要 CREATE ROUTINE 权限。
CREATE TEMPORARY TABLE tmp_mxcloud_column_doc (
    table_name VARCHAR(64) NOT NULL,
    column_name VARCHAR(64) NOT NULL,
    description VARCHAR(255) NOT NULL,
    PRIMARY KEY (table_name, column_name)
);

INSERT INTO tmp_mxcloud_column_doc (table_name, column_name, description) VALUES

    ('infra_paid_quota', 'tenant_id', '额度配置所属租户编号'),
    ('infra_paid_quota', 'rule_key', '收费接口额度规则标识，决定计量单位与统计周期'),
    ('infra_paid_quota', 'quota_value', '租户配置的请求额度，不超过对应规则的部署上限'),
    ('infra_paid_quota', 'revision', '额度配置的乐观锁版本号，从 1 递增'),
    ('infra_paid_quota_audit', 'tenant_id', '额度变更所属租户编号'),
    ('infra_paid_quota_audit', 'rule_key', '本次变更对应的收费接口额度规则标识'),
    ('infra_paid_quota_audit', 'actor_id', '修改额度的管理员编号'),
    ('infra_paid_quota_audit', 'old_value', '变更前的生效额度'),
    ('infra_paid_quota_audit', 'new_value', '变更后的租户额度'),
    ('infra_paid_quota_audit', 'revision', '本次变更生效后的配置版本号'),
    ('infra_paid_quota_audit', 'changed_at', '额度变更记录写入时间'),
    ('pay_order', 'mall_app_id', '下单时关联的商城应用编号；旧入口可为空'),
    ('pay_order', 'mall_channel_id', '下单时绑定的支付渠道编号；旧入口可为空'),
    ('pay_order', 'mall_refund_notify_url', '下单时确定的商城退款业务通知地址；旧入口可为空'),
    ('product_sku_stock_log', 'creator', '创建者'),
    ('product_sku_stock_log', 'create_time', '创建时间'),
    ('product_sku_stock_log', 'updater', '更新者'),
    ('product_sku_stock_log', 'update_time', '更新时间'),
    ('product_sku_stock_log', 'deleted', '是否已删除'),
    ('promotion_mall_app', 'id', '商城应用编号'),
    ('promotion_mall_app', 'tenant_id', '商城应用所属租户编号'),
    ('promotion_mall_app', 'name', '商城应用名称'),
    ('promotion_mall_app', 'app_key', '全局唯一的公开应用路由标识，不用于鉴权'),
    ('promotion_mall_app', 'mini_app_id', '已登记的小程序 AppID；非小程序入口可为空'),
    ('promotion_mall_app', 'enabled', '是否启用商城应用'),
    ('promotion_mall_app', 'decoration', '已发布的应用装修快照 JSON；未发布时为空'),
    ('promotion_mall_app_page', 'id', '独立页面编号'),
    ('promotion_mall_app_page', 'tenant_id', '页面所属租户编号'),
    ('promotion_mall_app_page', 'app_id', '页面所属商城应用编号'),
    ('promotion_mall_app_page', 'name', '独立页面名称'),
    ('promotion_mall_app_page', 'page_key', '当前商城应用内唯一的公开页面标识'),
    ('promotion_mall_app_page', 'diy_page_id', '用于发布的页面装修源记录编号'),
    ('promotion_mall_app_page', 'enabled', '是否启用独立页面'),
    ('promotion_mall_app_page', 'snapshot', '已发布的独立页面快照 JSON；未发布时为空'),
    ('system_notify_template_role', 'tenant_id', '配置接收角色的租户编号'),
    ('system_notify_template_role', 'template_id', '站内信模板编号'),
    ('system_notify_template_role', 'role_id', '本租户接收该模板通知的角色编号'),
    ('trade_after_sale', 'qualified_count', '本店仓库验收合格的退货件数；NULL 表示未登记'),
    ('trade_after_sale_evidence', 'attachment_ref', '售后私有凭证引用标识，不是公开访问地址'),
    ('trade_after_sale_evidence', 'tenant_id', '凭证所属租户编号'),
    ('trade_after_sale_evidence', 'user_id', '上传凭证的会员编号'),
    ('trade_after_sale_evidence', 'order_item_id', '凭证对应的交易订单项编号'),
    ('trade_after_sale_evidence', 'after_sale_id', '已绑定的售后单编号；草稿为空'),
    ('trade_after_sale_evidence', 'media_type', '图片重新编码后的 MIME 类型'),
    ('trade_after_sale_evidence', 'content', '校验并重新编码后的图片二进制内容'),
    ('trade_after_sale_evidence', 'create_time', '凭证上传时间'),
    ('trade_after_sale_evidence', 'expires_at', '未绑定草稿的到期时间；绑定售后单后为空'),
    ('trade_lifecycle_outbox', 'id', '通知任务编号'),
    ('trade_lifecycle_outbox', 'tenant_id', '订单所属租户编号'),
    ('trade_lifecycle_outbox', 'event_type', '订单、售后或自动发货的业务事件类型'),
    ('trade_lifecycle_outbox', 'subject_id', '事件幂等主体编号：优先取异常记录，其次售后单，最后交易订单'),
    ('trade_lifecycle_outbox', 'order_id', '交易订单编号'),
    ('trade_lifecycle_outbox', 'order_no', '事件发生时的交易订单号'),
    ('trade_lifecycle_outbox', 'after_sale_id', '关联的售后单编号；非售后事件为空'),
    ('trade_lifecycle_outbox', 'member_id', '订单会员编号，可为空'),
    ('trade_lifecycle_outbox', 'incident_id', '关联的自动发货异常记录编号；非异常事件为空'),
    ('trade_lifecycle_outbox', 'recipient_id', '接收会员或管理员编号；无会员的路由任务取 0'),
    ('trade_lifecycle_outbox', 'channel', '任务通道：路由拆分、站内信、邮件或短信；投递通道区分会员和管理员'),
    ('trade_lifecycle_outbox', 'template_code', '投递使用的框架消息模板编码；路由拆分时为空字符串'),
    ('trade_lifecycle_outbox', 'status', '任务状态，区分待处理、已拆分、送达、已提交、阻塞、失败及结果未知'),
    ('trade_lifecycle_outbox', 'send_id', '框架返回的站内信或发送记录编号；未取得时为空'),
    ('trade_lifecycle_outbox', 'attempts', '本地事务处理失败的累计次数'),
    ('trade_lifecycle_outbox', 'available_at', '处于待处理状态时允许下次处理的时间'),
    ('trade_lifecycle_outbox', 'create_time', '通知任务创建时间'),
    ('trade_mall_app_pay_binding', 'tenant_id', '商城应用与支付应用所属租户编号'),
    ('trade_mall_app_pay_binding', 'mall_app_id', '商城应用编号'),
    ('trade_mall_app_pay_binding', 'pay_app_id', '绑定的支付应用编号'),
    ('trade_mall_app_pay_binding', 'channel_id', '绑定的支付渠道编号'),
    ('trade_order_create_request', 'tenant_id', '订单所属租户编号'),
    ('trade_order_create_request', 'user_id', '下单会员编号'),
    ('trade_order_create_request', 'client_request_id', '客户端生成的下单请求 UUID；同租户、同会员内唯一'),
    ('trade_order_create_request', 'fingerprint', '下单意图的 SHA-256 摘要，用于识别同一请求号下的参数变化'),
    ('trade_order_create_request', 'order_id', '创建成功的交易订单编号；未完成时为空'),
    ('trade_order_create_request', 'pay_order_id', '交易订单关联的支付订单编号，可为空'),
    ('trade_order_create_request', 'create_time', '首次接受该下单请求的时间'),
    ('trade_order_item', 'delivery_excluded', '是否已取消此订单项的人工发货履约；取消的商品不计入包裹');


CREATE TEMPORARY TABLE tmp_mxcloud_column_plan (
    table_name VARCHAR(64) NOT NULL,
    ordinal_position INT NOT NULL,
    clause_text TEXT,
    definition_supported BOOLEAN NOT NULL,
    CONSTRAINT ck_mxcloud_documented_column_definition CHECK (definition_supported = TRUE)
);

INSERT INTO tmp_mxcloud_column_plan (table_name, ordinal_position, clause_text, definition_supported)
SELECT d.table_name, COALESCE(c.ordinal_position, 0),
       CASE WHEN TRIM(c.column_comment) = '' THEN CONCAT(
           'MODIFY COLUMN `', d.column_name, '` ', c.column_type,
           IF(c.character_set_name IS NULL, '', CONCAT(' CHARACTER SET ', c.character_set_name, ' COLLATE ', c.collation_name)),
           IF(c.is_nullable = 'YES', ' NULL', ' NOT NULL'),
           CASE
               WHEN c.column_default IS NULL THEN ''
               WHEN c.data_type = 'bit' OR c.extra LIKE '%DEFAULT_GENERATED%'
                   THEN CONCAT(' DEFAULT ', c.column_default)
               ELSE CONCAT(' DEFAULT ''', c.column_default, '''')
           END,
           IF(TRIM(REPLACE(c.extra, 'DEFAULT_GENERATED', '')) = '', '',
              CONCAT(' ', TRIM(REPLACE(c.extra, 'DEFAULT_GENERATED', '')))),
           ' COMMENT ''', REPLACE(d.description, '''', ''''''), ''''
       ) END,
       CASE
           WHEN c.column_name IS NULL THEN FALSE
           WHEN TRIM(c.column_comment) <> '' THEN TRUE
           ELSE c.data_type IN ('bigint', 'int', 'tinyint', 'bit', 'varchar', 'char', 'mediumtext', 'mediumblob', 'datetime', 'timestamp')
               AND c.generation_expression = ''
               AND c.extra IN ('', 'auto_increment', 'DEFAULT_GENERATED', 'DEFAULT_GENERATED on update CURRENT_TIMESTAMP', 'on update CURRENT_TIMESTAMP')
               AND (c.column_default IS NULL OR
                   CASE
                       WHEN c.data_type = 'bit' THEN c.column_default REGEXP '^b''[01]+''$'
                       WHEN c.extra LIKE '%DEFAULT_GENERATED%' THEN UPPER(c.column_default) IN ('CURRENT_TIMESTAMP', 'CURRENT_TIMESTAMP()')
                       ELSE LOCATE(CHAR(39), c.column_default) = 0 AND LOCATE(CHAR(92), c.column_default) = 0
                   END)
       END
FROM tmp_mxcloud_column_doc AS d
LEFT JOIN information_schema.columns AS c
       ON c.table_schema = DATABASE() AND c.table_name = d.table_name AND c.column_name = d.column_name;

SET @mxcloud_old_group_concat_max_len = @@session.group_concat_max_len;
SET SESSION group_concat_max_len = 1048576;

-- 同一表内的缺失注释合并成一次 ALTER；不允许自动回退到复制整表的算法或排他锁。
CREATE TEMPORARY TABLE tmp_mxcloud_table_plan AS
SELECT table_name, CONCAT('ALTER TABLE `', table_name, '` ',
                          GROUP_CONCAT(clause_text ORDER BY ordinal_position SEPARATOR ', '),
                          ', ALGORITHM=INPLACE, LOCK=NONE') AS ddl
FROM tmp_mxcloud_column_plan
WHERE clause_text IS NOT NULL
GROUP BY table_name;

SET SESSION group_concat_max_len = @mxcloud_old_group_concat_max_len;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'infra_paid_quota'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'infra_paid_quota_audit'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'pay_order'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'product_sku_stock_log'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'promotion_mall_app'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'promotion_mall_app_page'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'system_notify_template_role'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'trade_after_sale'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'trade_after_sale_evidence'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'trade_lifecycle_outbox'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'trade_mall_app_pay_binding'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'trade_order_create_request'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

SET @mxcloud_comment_ddl = COALESCE((SELECT ddl FROM tmp_mxcloud_table_plan WHERE table_name = 'trade_order_item'), 'DO 0');
PREPARE mxcloud_comment_stmt FROM @mxcloud_comment_ddl;
EXECUTE mxcloud_comment_stmt;
DEALLOCATE PREPARE mxcloud_comment_stmt;

DROP TEMPORARY TABLE tmp_mxcloud_table_plan, tmp_mxcloud_column_plan, tmp_mxcloud_column_doc;
SET @mxcloud_comment_ddl = NULL, @mxcloud_old_group_concat_max_len = NULL;
