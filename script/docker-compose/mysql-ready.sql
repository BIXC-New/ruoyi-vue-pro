-- 只读探针：仅单行 1 表示就绪。请以应用账号连接目标数据库执行。
SELECT
    (SELECT COUNT(*) FROM information_schema.tables
     WHERE table_schema = DATABASE() AND table_name IN (
        'qrtz_blob_triggers', 'qrtz_calendars', 'qrtz_cron_triggers',
        'qrtz_fired_triggers', 'qrtz_job_details', 'qrtz_locks',
        'qrtz_paused_trigger_grps', 'qrtz_scheduler_state', 'qrtz_simple_triggers',
        'qrtz_simprop_triggers', 'qrtz_triggers', 'trade_mall_locale',
        'product_sku_stock_log'
     )) = 13
    AND EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                AND table_name = 'system_users' AND column_name = 'theme_preference'
                AND data_type = 'varchar' AND character_maximum_length >= 255)
    AND (SELECT COUNT(*) FROM information_schema.columns
         WHERE table_schema = DATABASE() AND data_type = 'json'
           AND ((column_name = 'translations' AND table_name IN (
        'product_spu', 'product_category', 'product_brand',
        'product_property', 'product_property_value', 'promotion_seckill_activity',
        'promotion_combination_activity', 'promotion_bargain_activity', 'promotion_reward_activity',
        'promotion_point_activity', 'promotion_discount_activity', 'trade_delivery_express',
        'trade_delivery_pick_up_store', 'promotion_article', 'promotion_article_category',
        'promotion_banner', 'promotion_coupon_template', 'promotion_diy_template',
        'promotion_diy_page'
           )) OR (table_name = 'trade_config' AND column_name = 'after_sale_reason_translations'))) = 20
    AND EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = 'trade_order_item'
                  AND column_name = 'delivery_excluded')
    AND EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = 'trade_after_sale'
                  AND column_name = 'qualified_count' AND data_type = 'int')
    AND (SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index)
         FROM information_schema.statistics WHERE table_schema = DATABASE()
           AND table_name = 'product_sku_stock_log' AND index_name = 'uk_sku_stock_event'
           AND non_unique = 0) = 'tenant_id,event_type,event_key'
    AND (SELECT COUNT(DISTINCT page.component) FROM system_menu page
         JOIN system_menu child ON child.parent_id = page.id
         WHERE page.deleted = 0 AND child.deleted = 0 AND (
             (page.component = 'mall/trade/orderException/index' AND child.permission = 'trade:order-exception:query')
             OR (page.component = 'mall/product/lowStock/index' AND child.permission = 'product:sku:stock-log:query')
         )) = 2
    AND (SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index)
         FROM information_schema.statistics WHERE table_schema = DATABASE()
           AND table_name = 'trade_order_create_request' AND index_name = 'PRIMARY'
           AND non_unique = 0) = 'tenant_id,user_id,client_request_id'
    AND EXISTS (SELECT 1 FROM system_menu
                WHERE permission = 'infra:file:upload' AND deleted = b'0')
    AND EXISTS (SELECT 1 FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'trade_after_sale_evidence')
    AND EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = 'trade_after_sale'
                AND column_name = 'apply_pic_urls' AND character_maximum_length >= 512)
    AND EXISTS (SELECT 1 FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'system_notify_template_role')
    AND EXISTS (SELECT 1 FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'trade_lifecycle_outbox')
    AND (SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index SEPARATOR ',')
         FROM information_schema.statistics
         WHERE table_schema = DATABASE() AND table_name = 'trade_lifecycle_outbox'
           AND index_name = 'uk_trade_lifecycle_delivery' AND non_unique = 0)
         = 'tenant_id,event_type,subject_id,recipient_id,channel'
    AND (SELECT COUNT(*) FROM information_schema.tables
         WHERE table_schema = DATABASE()
           AND table_name IN ('promotion_mall_app', 'promotion_mall_app_page')) = 2
    AND EXISTS (SELECT 1 FROM system_menu
                WHERE permission = 'promotion:mall-app-page:publish' AND deleted = b'0')
    AND EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE()
                AND table_name = 'trade_mall_app_pay_binding')
    AND (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE()
                AND table_name = 'pay_order' AND column_name IN ('mall_app_id','mall_channel_id','mall_refund_notify_url')) = 3
    AND (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()
                AND table_name IN ('infra_paid_quota','infra_paid_quota_audit')) = 2
    AND EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = 'infra_file'
                  AND column_name = 'owner_tenant_id' AND data_type = 'bigint')
    AND (SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index)
         FROM information_schema.statistics WHERE table_schema = DATABASE()
           AND table_name = 'infra_file' AND index_name = 'idx_infra_file_owner_id') = 'owner_tenant_id,id'
    AND (SELECT COUNT(*) FROM system_menu AS child WHERE child.deleted = b'0'
           AND child.permission = 'system:notify-template:recipient-update'
           AND EXISTS (SELECT 1 FROM system_menu AS query_button
                       WHERE query_button.deleted = b'0'
                           AND query_button.permission = 'system:notify-template:query'
                           AND query_button.parent_id = child.parent_id)) = 1
    AND (SELECT COUNT(*) FROM system_menu WHERE deleted = b'0'
           AND permission = 'pay:channel:rotate-credential') = 1
    AS ready;
