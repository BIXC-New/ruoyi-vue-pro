-- 暮雪商城 / 日常选物演示商品 v1
-- 仅用于已有商城结构的独立开发库。先选库、上传 images/，再填写本段。
-- 以独立连接执行整个文件，不要使用 --force 或在已有事务里执行。
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;
SET @mx_demo_allow_import = 0;              -- 确认是演示租户后改为 1
SET @mx_demo_tenant_id = NULL;               -- 填当前开发环境的数字租户 ID
SET @mx_demo_image_base = NULL;              -- 图片包根地址（不是 images/ 目录）
SET @mx_demo_delivery_template_id = NULL;   -- 可选，同租户已配置的按件快递运费模板 ID

DELIMITER $$
CREATE PROCEDURE mx_mall_demo_daily_v1_4c36_import()
SQL SECURITY INVOKER
main: BEGIN
    DECLARE v_tenant BIGINT;
    DECLARE v_freight BIGINT;
    DECLARE v_base_url VARCHAR(160);
    DECLARE v_lock_name VARCHAR(64);
    DECLARE v_locked BOOLEAN DEFAULT FALSE;
    DECLARE v_error VARCHAR(255);
    DECLARE v_prefix VARCHAR(32) DEFAULT 'mx.demo.daily.v1:';
    DECLARE v_brand_id BIGINT;
    DECLARE v_brand_name VARCHAR(30) DEFAULT '暮雪日用（演示）';
    DECLARE v_root_id BIGINT;
    DECLARE v_leaf_id BIGINT;
    DECLARE v_spu_id BIGINT;
    DECLARE v_matching INT;
    DECLARE v_brand_rows INT;
    DECLARE v_category_rows INT;
    DECLARE v_spu_rows INT;
    DECLARE v_sku_rows INT;
    DECLARE v_replay BOOLEAN;
    DECLARE v_categories JSON;
    DECLARE v_products JSON;
    DECLARE v_row JSON;
    DECLARE v_i INT DEFAULT 0;
    DECLARE v_key VARCHAR(32);
    DECLARE v_category_key VARCHAR(32);
    DECLARE v_name VARCHAR(128);
    DECLARE v_leaf_name VARCHAR(60);
    DECLARE v_image VARCHAR(200);
    DECLARE v_sku_code VARCHAR(64);
    DECLARE v_price INT;
    DECLARE v_cost INT;
    DECLARE v_stock INT;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        GET DIAGNOSTICS CONDITION 1 v_error = MESSAGE_TEXT;
        ROLLBACK;
        IF v_locked THEN
            DO RELEASE_LOCK(v_lock_name);
        END IF;
        SET @mx_demo_ok = 0, @mx_demo_note = v_error;
    END;

    SET @mx_demo_ok = 0;
    IF DATABASE() IS NULL OR COALESCE(@mx_demo_allow_import, 0) <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '请选择独立开发库并确认 @mx_demo_allow_import = 1';
    END IF;
    IF @mx_demo_tenant_id IS NULL
            OR NOT REGEXP_LIKE(CAST(@mx_demo_tenant_id AS CHAR), '^[1-9][0-9]{0,17}$', 'c') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '必须填写一个有效的目标租户 ID';
    END IF;
    SET v_tenant = CAST(@mx_demo_tenant_id AS UNSIGNED);

    IF @mx_demo_image_base IS NULL OR CHAR_LENGTH(@mx_demo_image_base) > 160
            OR NOT REGEXP_LIKE(@mx_demo_image_base,
                 '^https?://[A-Za-z0-9][A-Za-z0-9.-]*(:[0-9]{1,5})?(/[A-Za-z0-9._~-]+)*/?$', 'c')
            OR REGEXP_LIKE(@mx_demo_image_base, '/[.]{1,2}(/|$)', 'c') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '图片包根地址须为有效 HTTP(S) URL，不得含参数、凭据或相对路径';
    END IF;
    SET v_base_url = TRIM(TRAILING '/' FROM @mx_demo_image_base);

    IF @mx_demo_delivery_template_id IS NOT NULL THEN
        IF NOT REGEXP_LIKE(CAST(@mx_demo_delivery_template_id AS CHAR), '^[1-9][0-9]{0,17}$', 'c') THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '快递模板 ID 必须为正整数或 NULL';
        END IF;
        SET v_freight = CAST(@mx_demo_delivery_template_id AS UNSIGNED);
    END IF;

    IF (SELECT COUNT(*) FROM information_schema.tables
        WHERE table_schema = DATABASE() AND engine = 'InnoDB'
          AND table_name IN ('system_tenant', 'product_brand', 'product_category', 'product_spu', 'product_sku')) <> 5
        OR (SELECT COUNT(*) FROM information_schema.columns
            WHERE table_schema = DATABASE() AND column_name = 'translations'
              AND table_name IN ('product_brand', 'product_category', 'product_spu')) <> 3 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '商城表或语言字段缺失，请先完成项目数据库初始化与升级';
    END IF;

    -- 同库同租户的重复执行串行化，防止两次导入同时开始。
    SET v_lock_name = SHA2(CONCAT(DATABASE(), ':mx-demo-catalog:', v_tenant), 256);
    SET v_locked = COALESCE(GET_LOCK(v_lock_name, 10), 0) = 1;
    IF NOT v_locked THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '该租户有目录导入进行中，请稍后重试';
    END IF;
    START TRANSACTION;

    -- 锁定所选租户；不从默认租户、其他租户或已有同名商品推断目标。
    SET v_matching = NULL;
    SELECT 1 INTO v_matching FROM system_tenant
    WHERE id = v_tenant AND status = 0 AND deleted = b'0' AND expire_time > CURRENT_TIMESTAMP
    FOR UPDATE;
    IF v_matching IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '目标租户不存在、停用、删除或已过期';
    END IF;
    IF v_freight IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM trade_delivery_express_template
        WHERE id = v_freight AND tenant_id = v_tenant AND charge_mode = 1 AND deleted = b'0'
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '快递模板须为同租户存在且未删除的按件模板';
    END IF;

    -- 创建人标记仅用于识别本素材包。正常商品编辑、库存变动不会被重导覆盖。
    SELECT COUNT(*) INTO v_brand_rows FROM product_brand
    WHERE tenant_id = v_tenant AND creator LIKE CONCAT(v_prefix, '%');
    SELECT COUNT(*) INTO v_category_rows FROM product_category
    WHERE tenant_id = v_tenant AND creator LIKE CONCAT(v_prefix, '%');
    SELECT COUNT(*) INTO v_spu_rows FROM product_spu
    WHERE tenant_id = v_tenant AND creator LIKE CONCAT(v_prefix, '%');
    SELECT COUNT(*) INTO v_sku_rows FROM product_sku
    WHERE tenant_id = v_tenant AND creator LIKE CONCAT(v_prefix, '%');

    SET v_replay = v_brand_rows + v_category_rows + v_spu_rows + v_sku_rows > 0;
    IF v_replay AND (v_brand_rows <> 1 OR v_category_rows <> 8 OR v_spu_rows <> 8 OR v_sku_rows <> 8) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已有的演示目录不完整；为保护现有商品，本次未改动';
    END IF;

    SET v_categories = JSON_ARRAY(
        JSON_OBJECT(
            'slug', 'travel',
            'name', '旅行收纳',
            'leaf', '随行整理',
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT('name', 'Travel Organization'),
                'ja', JSON_OBJECT('name', '旅の収納'),
                'fr', JSON_OBJECT('name', 'Rangement de voyage')
            ),
            'leafTranslations', JSON_OBJECT(
                'en', JSON_OBJECT('name', 'On-the-go Essentials'),
                'ja', JSON_OBJECT('name', '持ち歩き用品'),
                'fr', JSON_OBJECT('name', 'Essentiels à emporter')
            )
        ),
        JSON_OBJECT(
            'slug', 'home-fragrance',
            'name', '居家香氛',
            'leaf', '日常香氛',
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT('name', 'Home Fragrance'),
                'ja', JSON_OBJECT('name', 'ホームフレグランス'),
                'fr', JSON_OBJECT('name', 'Parfums d’intérieur')
            ),
            'leafTranslations', JSON_OBJECT(
                'en', JSON_OBJECT('name', 'Everyday Scents'),
                'ja', JSON_OBJECT('name', '日々の香り'),
                'fr', JSON_OBJECT('name', 'Parfums du quotidien')
            )
        ),
        JSON_OBJECT(
            'slug', 'sleep',
            'name', '舒眠织物',
            'leaf', '床边织物',
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT('name', 'Sleep Textiles'),
                'ja', JSON_OBJECT('name', '寝室の布もの'),
                'fr', JSON_OBJECT('name', 'Textiles de nuit')
            ),
            'leafTranslations', JSON_OBJECT(
                'en', JSON_OBJECT('name', 'Bedside Textiles'),
                'ja', JSON_OBJECT('name', 'ベッドまわりの布もの'),
                'fr', JSON_OBJECT('name', 'Textiles du chevet')
            )
        ),
        JSON_OBJECT(
            'slug', 'desk',
            'name', '桌面器物',
            'leaf', '桌面日用',
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT('name', 'Desktop Objects'),
                'ja', JSON_OBJECT('name', 'デスク小物'),
                'fr', JSON_OBJECT('name', 'Objets de bureau')
            ),
            'leafTranslations', JSON_OBJECT(
                'en', JSON_OBJECT('name', 'Desk Essentials'),
                'ja', JSON_OBJECT('name', '机の上の日用品'),
                'fr', JSON_OBJECT('name', 'Essentiels du bureau')
            )
        )
    );

    SET v_products = JSON_ARRAY(
        JSON_OBJECT(
            'slug', 'travel-pouch',
            'category', 'travel',
            'name', '霁雾旅行收纳包',
            'keyword', '旅行收纳包，洗漱包，随行收纳',
            'intro', '洗漱小件和随身杂物集中放，出门或抵达时都好取。',
            'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27);overflow-wrap:break-word">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:28px">出门用的，集中放</h2>
      <div style="width:34px;height:2px;margin:13px 0;background-color:var(--shop-accent-text,#2d6150);border-radius:1px"><span> </span></div>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65">把洗漱小件、耳塞和取用频繁的物品留在手边。抵达后整包提出来，不用翻遍行李。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;width:100%;max-width:420px;margin:0 auto">
      <img src="__MX_IMAGE_BASE__/images/travel-pouch.jpg" alt="霁雾旅行收纳包" style="display:block;width:100%;height:auto;border-radius:12px" />
    </div>
  </div>
  <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:21px;margin-top:23px;margin-bottom:11px">日常使用</h3>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px">
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">短途行李</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">洗漱用品与衣物分开放，落地后直接取出收纳包。</p>
    </div>
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">日常通勤</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">把常用小件留在同一个包里，换背包时一起带走。</p>
    </div>
  </div>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px;margin-top:14px">
    <div style="flex:1 1 230px;min-width:0;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:19px">演示规格</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">用途</strong>
        <span>洗漱小件、随身杂物</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">规格</strong>
        <span>默认规格</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">包装示例</strong>
        <span>收纳包 1 个</span>
      </p>
    </div>
    <div style="flex:1 1 230px;min-width:0;padding:16px;border-radius:14px;background-color:var(--shop-promo-bg,#edf4ef)">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;color:var(--shop-promo-text,#28543e);font-size:19px">使用与保养</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:10px">液体先装进密封分装瓶，尖锐物单独套好。清洁方式以实物洗护标签为准。</p>
    </div>
  </div>
</div>',
            'price', 6990,
            'cost', 3200,
            'stock', 36,
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT(
                    'name', 'Clear Mist Travel Pouch',
                    'introduction', 'Gather travel toiletries so they are easy to find on arrival.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Clear Mist Travel Pouch</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Gather travel toiletries so they are easy to find on arrival.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/travel-pouch.jpg" alt="Clear Mist Travel Pouch" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">In the box</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">One travel pouch.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Demo item. Images are for display only.</p>
  </div>
</div>'
                ),
                'ja', JSON_OBJECT(
                    'name', '晴れ霧のトラベルポーチ',
                    'introduction', '洗面小物をひとまとめにして、着いてからも取り出しやすく。',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">晴れ霧のトラベルポーチ</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">洗面小物をひとまとめにして、着いてからも取り出しやすく。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/travel-pouch.jpg" alt="晴れ霧のトラベルポーチ" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">セット内容</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">トラベルポーチ 1 点。</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">展示用のサンプルです。画像はイメージです。</p>
  </div>
</div>'
                ),
                'fr', JSON_OBJECT(
                    'name', 'Trousse de voyage Brume claire',
                    'introduction', 'Gardez vos petits articles de toilette à portée de main en déplacement.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Trousse de voyage Brume claire</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Gardez vos petits articles de toilette à portée de main en déplacement.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/travel-pouch.jpg" alt="Trousse de voyage Brume claire" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">Dans la boîte</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">Une trousse de voyage.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Article de démonstration. Photos non contractuelles.</p>
  </div>
</div>'
                )
            )
        ),
        JSON_OBJECT(
            'slug', 'tech-organizer',
            'category', 'travel',
            'name', '山行数码整理包',
            'keyword', '数码整理包，充电线收纳，随行收纳',
            'intro', '充电线、转接头和小配件一起收，换包不必逐件找。',
            'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27);overflow-wrap:break-word">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:28px">线材各有各的位置</h2>
      <div style="width:34px;height:2px;margin:13px 0;background-color:var(--shop-accent-text,#2d6150);border-radius:1px"><span> </span></div>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65">把数据线、充电头和转接头集中收好。一打开就能分清随身的几件东西。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;width:100%;max-width:420px;margin:0 auto">
      <img src="__MX_IMAGE_BASE__/images/tech-organizer.jpg" alt="山行数码整理包" style="display:block;width:100%;height:auto;border-radius:12px" />
    </div>
  </div>
  <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:21px;margin-top:23px;margin-bottom:11px">日常使用</h3>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px">
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">上桌就能用</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">常用线材卷好放在靠外的位置，到办公室可以先取这一根。</p>
    </div>
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">换包不漏带</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">出差前把充电头和对应的线成组收好，整包转入行李。</p>
    </div>
  </div>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px;margin-top:14px">
    <div style="flex:1 1 230px;min-width:0;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:19px">演示规格</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">用途</strong>
        <span>数据线、转接头等小型配件</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">规格</strong>
        <span>默认规格</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">包装示例</strong>
        <span>数码整理包 1 个，不含配件</span>
      </p>
    </div>
    <div style="flex:1 1 230px;min-width:0;padding:16px;border-radius:14px;background-color:var(--shop-promo-bg,#edf4ef)">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;color:var(--shop-promo-text,#28543e);font-size:19px">使用与保养</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:10px">整理前先拔下线材并让充电器冷却；不要强行折压插头或在包内充电。</p>
    </div>
  </div>
</div>',
            'price', 8900,
            'cost', 4300,
            'stock', 30,
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT(
                    'name', 'Mountain Day Tech Organizer',
                    'introduction', 'Keep charging cables and adapters together when switching bags.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Mountain Day Tech Organizer</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Keep charging cables and adapters together when switching bags.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/tech-organizer.jpg" alt="Mountain Day Tech Organizer" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">In the box</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">One tech organizer.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Demo item. Images are for display only.</p>
  </div>
</div>'
                ),
                'ja', JSON_OBJECT(
                    'name', '山歩きのガジェットポーチ',
                    'introduction', '充電ケーブルや変換アダプターをまとめ、バッグの入れ替えを手軽に。',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">山歩きのガジェットポーチ</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">充電ケーブルや変換アダプターをまとめ、バッグの入れ替えを手軽に。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/tech-organizer.jpg" alt="山歩きのガジェットポーチ" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">セット内容</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">ガジェットポーチ 1 点。</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">展示用のサンプルです。画像はイメージです。</p>
  </div>
</div>'
                ),
                'fr', JSON_OBJECT(
                    'name', 'Pochette tech Escapade',
                    'introduction', 'Rassemblez câbles et adaptateurs pour passer facilement d’un sac à l’autre.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Pochette tech Escapade</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Rassemblez câbles et adaptateurs pour passer facilement d’un sac à l’autre.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/tech-organizer.jpg" alt="Pochette tech Escapade" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">Dans la boîte</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">Une pochette de rangement.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Article de démonstration. Photos non contractuelles.</p>
  </div>
</div>'
                )
            )
        ),
        JSON_OBJECT(
            'slug', 'reed-diffuser',
            'category', 'home-fragrance',
            'name', '雪松藤条香薰',
            'keyword', '香薰，藤条香薰，雪松香味',
            'intro', '清木调的摆放灵感，为玄关或书桌留一处安静角落。',
            'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27);overflow-wrap:break-word">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:28px">玄关里的一点木香</h2>
      <div style="width:34px;height:2px;margin:13px 0;background-color:var(--shop-accent-text,#2d6150);border-radius:1px"><span> </span></div>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65">以干净的木质调为主题。进门、换鞋、搁下钥匙，让香气出现在这些每天都经过的地方。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;width:100%;max-width:420px;margin:0 auto">
      <img src="__MX_IMAGE_BASE__/images/reed-diffuser.jpg" alt="雪松藤条香薰" style="display:block;width:100%;height:auto;border-radius:12px" />
    </div>
  </div>
  <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:21px;margin-top:23px;margin-bottom:11px">日常使用</h3>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px">
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">放在常经过的地方</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">玄关或客厅边几更适合随走动感受气味。选稳当的位置，必要时垫一只托碟。</p>
    </div>
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">从淡一点开始</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">先少放几根藤条，感受空间中的气味，再按喜好增减。</p>
    </div>
  </div>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px;margin-top:14px">
    <div style="flex:1 1 230px;min-width:0;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:19px">演示规格</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">香调设定</strong>
        <span>雪松木质调</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">形式</strong>
        <span>藤条扩香</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">包装示例</strong>
        <span>香薰瓶与藤条 1 组</span>
      </p>
    </div>
    <div style="flex:1 1 230px;min-width:0;padding:16px;border-radius:14px;background-color:var(--shop-promo-bg,#edf4ef)">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;color:var(--shop-promo-text,#28543e);font-size:19px">使用与保养</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:10px">保持通风，远离明火和儿童、宠物可触及的位置。不要饮用或直接接触皮肤；使用以实物标签为准。</p>
    </div>
  </div>
</div>',
            'price', 9900,
            'cost', 5100,
            'stock', 28,
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT(
                    'name', 'Cedar Reed Diffuser',
                    'introduction', 'A woody note for a quiet corner on the desk or by the door.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Cedar Reed Diffuser</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">A woody note for a quiet corner on the desk or by the door.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/reed-diffuser.jpg" alt="Cedar Reed Diffuser" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">In the box</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">One diffuser bottle and one set of reeds.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Demo item. Images are for display only.</p>
  </div>
</div>'
                ),
                'ja', JSON_OBJECT(
                    'name', 'シダーのリードディフューザー',
                    'introduction', '玄関や机の静かな一角に、木を思わせる香り。',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">シダーのリードディフューザー</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">玄関や机の静かな一角に、木を思わせる香り。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/reed-diffuser.jpg" alt="シダーのリードディフューザー" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">セット内容</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">ディフューザーボトルとリード 1 組。</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">展示用のサンプルです。画像はイメージです。</p>
  </div>
</div>'
                ),
                'fr', JSON_OBJECT(
                    'name', 'Diffuseur à tiges Cèdre',
                    'introduction', 'Une note boisée pour un coin calme du bureau ou de l’entrée.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Diffuseur à tiges Cèdre</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Une note boisée pour un coin calme du bureau ou de l’entrée.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/reed-diffuser.jpg" alt="Diffuseur à tiges Cèdre" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">Dans la boîte</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">Un flacon diffuseur et un jeu de tiges.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Article de démonstration. Photos non contractuelles.</p>
  </div>
</div>'
                )
            )
        ),
        JSON_OBJECT(
            'slug', 'amber-candle',
            'category', 'home-fragrance',
            'name', '暮光琥珀香氛蜡烛',
            'keyword', '香氛蜡烛，暖香，琥珀色',
            'intro', '琥珀色罐身搭配暖调香气，放在阅读桌边或客厅一角。',
            'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27);overflow-wrap:break-word">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:28px">留一点暖意给傍晚</h2>
      <div style="width:34px;height:2px;margin:13px 0;background-color:var(--shop-accent-text,#2d6150);border-radius:1px"><span> </span></div>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65">琥珀色调配合暖香设定，适合收拾完房间、打算安静读一会儿的时候。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;width:100%;max-width:420px;margin:0 auto">
      <img src="__MX_IMAGE_BASE__/images/amber-candle.jpg" alt="暮光琥珀香氛蜡烛" style="display:block;width:100%;height:auto;border-radius:12px" />
    </div>
  </div>
  <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:21px;margin-top:23px;margin-bottom:11px">日常使用</h3>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px">
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">摆得稳，再点燃</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">选择平整、耐热的表面，周围留空，不贴着书页或窗帘。</p>
    </div>
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">熄灭后再收起</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">让容器自然冷却，等蜡面凝固后再移动或清理。</p>
    </div>
  </div>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px;margin-top:14px">
    <div style="flex:1 1 230px;min-width:0;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:19px">演示规格</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">香调设定</strong>
        <span>琥珀暖香</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">形式</strong>
        <span>罐装蜡烛</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">包装示例</strong>
        <span>香氛蜡烛 1 罐</span>
      </p>
    </div>
    <div style="flex:1 1 230px;min-width:0;padding:16px;border-radius:14px;background-color:var(--shop-promo-bg,#edf4ef)">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;color:var(--shop-promo-text,#28543e);font-size:19px">使用与保养</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:10px">燃烧时须有人照看，离开房间或入睡前熄灭。不要在有风或儿童、宠物容易碰到的地方点燃。</p>
    </div>
  </div>
</div>',
            'price', 7900,
            'cost', 3500,
            'stock', 24,
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT(
                    'name', 'Twilight Amber Scented Candle',
                    'introduction', 'An amber jar and a warm scent for a quiet reading nook.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Twilight Amber Scented Candle</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">An amber jar and a warm scent for a quiet reading nook.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/amber-candle.jpg" alt="Twilight Amber Scented Candle" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">In the box</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">One jar candle.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Demo item. Images are for display only.</p>
  </div>
</div>'
                ),
                'ja', JSON_OBJECT(
                    'name', '夕暮れのアンバーキャンドル',
                    'introduction', '琥珀色の容器と温かみのある香りで、読書のひと隅に。',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">夕暮れのアンバーキャンドル</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">琥珀色の容器と温かみのある香りで、読書のひと隅に。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/amber-candle.jpg" alt="夕暮れのアンバーキャンドル" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">セット内容</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">容器入りキャンドル 1 点。</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">展示用のサンプルです。画像はイメージです。</p>
  </div>
</div>'
                ),
                'fr', JSON_OBJECT(
                    'name', 'Bougie parfumée Ambre du soir',
                    'introduction', 'Un pot ambré et un parfum chaleureux pour un coin lecture.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Bougie parfumée Ambre du soir</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Un pot ambré et un parfum chaleureux pour un coin lecture.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/amber-candle.jpg" alt="Bougie parfumée Ambre du soir" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">Dans la boîte</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">Une bougie en pot.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Article de démonstration. Photos non contractuelles.</p>
  </div>
</div>'
                )
            )
        ),
        JSON_OBJECT(
            'slug', 'sleep-mask',
            'category', 'sleep',
            'name', '云绒遮光眼罩',
            'keyword', '眼罩，遮光眼罩，午休眼罩',
            'intro', '午休、旅途小憩都能带上，让眼周少一点光线干扰。',
            'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27);overflow-wrap:break-word">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:28px">午休时，把光放在外面</h2>
      <div style="width:34px;height:2px;margin:13px 0;background-color:var(--shop-accent-text,#2d6150);border-radius:1px"><span> </span></div>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65">午睡和旅途小憩时多一层遮挡。佩戴以舒服为准，给自己留一会儿安静。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;width:100%;max-width:420px;margin:0 auto">
      <img src="__MX_IMAGE_BASE__/images/sleep-mask.jpg" alt="云绒遮光眼罩" style="display:block;width:100%;height:auto;border-radius:12px" />
    </div>
  </div>
  <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:21px;margin-top:23px;margin-bottom:11px">日常使用</h3>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px">
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">午休小憩</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">把眼罩留在常用的休息处，戴上时调整到不勒的松紧。</p>
    </div>
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">旅途随身</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">单独放在干净的收纳袋里，不和钥匙等硬物混放。</p>
    </div>
  </div>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px;margin-top:14px">
    <div style="flex:1 1 230px;min-width:0;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:19px">演示规格</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">用途</strong>
        <span>休息时遮挡环境光</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">规格</strong>
        <span>默认规格</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">包装示例</strong>
        <span>眼罩 1 个</span>
      </p>
    </div>
    <div style="flex:1 1 230px;min-width:0;padding:16px;border-radius:14px;background-color:var(--shop-promo-bg,#edf4ef)">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;color:var(--shop-promo-text,#28543e);font-size:19px">使用与保养</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:10px">佩戴时不要压迫眼部。清洁与晾干方式请按实物标签操作。</p>
    </div>
  </div>
</div>',
            'price', 3900,
            'cost', 1600,
            'stock', 42,
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT(
                    'name', 'Cloud Sleep Mask',
                    'introduction', 'A simple eye cover for naps at home or while traveling.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Cloud Sleep Mask</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">A simple eye cover for naps at home or while traveling.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/sleep-mask.jpg" alt="Cloud Sleep Mask" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">In the box</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">One sleep mask.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Demo item. Images are for display only.</p>
  </div>
</div>'
                ),
                'ja', JSON_OBJECT(
                    'name', '雲ごこちアイマスク',
                    'introduction', '昼休みや旅先で、目元に入る光が気になるときに。',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">雲ごこちアイマスク</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">昼休みや旅先で、目元に入る光が気になるときに。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/sleep-mask.jpg" alt="雲ごこちアイマスク" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">セット内容</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">アイマスク 1 点。</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">展示用のサンプルです。画像はイメージです。</p>
  </div>
</div>'
                ),
                'fr', JSON_OBJECT(
                    'name', 'Masque de nuit Nuage',
                    'introduction', 'Un masque simple pour les siestes à la maison ou en voyage.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Masque de nuit Nuage</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Un masque simple pour les siestes à la maison ou en voyage.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/sleep-mask.jpg" alt="Masque de nuit Nuage" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">Dans la boîte</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">Un masque.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Article de démonstration. Photos non contractuelles.</p>
  </div>
</div>'
                )
            )
        ),
        JSON_OBJECT(
            'slug', 'cotton-pillowcase',
            'category', 'sleep',
            'name', '月白细棉枕套',
            'keyword', '枕套，细棉枕套，月白',
            'intro', '低饱和月白，换上即可和常用床品搭在一起。',
            'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27);overflow-wrap:break-word">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:28px">给床头留一方月白</h2>
      <div style="width:34px;height:2px;margin:13px 0;background-color:var(--shop-accent-text,#2d6150);border-radius:1px"><span> </span></div>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65">接近暖白的配色，搭配米色、灰色或素色床品都不抢眼。换上一只枕套，床头就清爽了。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;width:100%;max-width:420px;margin:0 auto">
      <img src="__MX_IMAGE_BASE__/images/cotton-pillowcase.jpg" alt="月白细棉枕套" style="display:block;width:100%;height:auto;border-radius:12px" />
    </div>
  </div>
  <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:21px;margin-top:23px;margin-bottom:11px">日常使用</h3>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px">
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">先量枕芯</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">以枕芯实际长宽核对枕套规格，避免太紧或余量太大。</p>
    </div>
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">换洗好搭配</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">素色作为常用款，换洗时也能接着用手头的床品。</p>
    </div>
  </div>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px;margin-top:14px">
    <div style="flex:1 1 230px;min-width:0;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:19px">演示规格</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">配色设定</strong>
        <span>月白</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">规格</strong>
        <span>默认规格</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">包装示例</strong>
        <span>枕套 1 件，不含枕芯</span>
      </p>
    </div>
    <div style="flex:1 1 230px;min-width:0;padding:16px;border-radius:14px;background-color:var(--shop-promo-bg,#edf4ef)">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;color:var(--shop-promo-text,#28543e);font-size:19px">使用与保养</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:10px">与深色织物分开洗；水温、熨烫和烘干要求以实物洗护标签为准。</p>
    </div>
  </div>
</div>',
            'price', 5900,
            'cost', 2600,
            'stock', 34,
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT(
                    'name', 'Moon White Cotton Pillowcase',
                    'introduction', 'A muted white that pairs easily with everyday bedding.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Moon White Cotton Pillowcase</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">A muted white that pairs easily with everyday bedding.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/cotton-pillowcase.jpg" alt="Moon White Cotton Pillowcase" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">In the box</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">One pillowcase; pillow insert not included.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Demo item. Images are for display only.</p>
  </div>
</div>'
                ),
                'ja', JSON_OBJECT(
                    'name', '月白の綿枕カバー',
                    'introduction', '落ち着いた月白で、普段の寝具に合わせやすく。',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">月白の綿枕カバー</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">落ち着いた月白で、普段の寝具に合わせやすく。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/cotton-pillowcase.jpg" alt="月白の綿枕カバー" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">セット内容</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">枕カバー 1 枚。枕本体は付属しません。</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">展示用のサンプルです。画像はイメージです。</p>
  </div>
</div>'
                ),
                'fr', JSON_OBJECT(
                    'name', 'Taie en coton Blanc de lune',
                    'introduction', 'Un blanc doux qui s’accorde facilement au linge de lit du quotidien.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Taie en coton Blanc de lune</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Un blanc doux qui s’accorde facilement au linge de lit du quotidien.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/cotton-pillowcase.jpg" alt="Taie en coton Blanc de lune" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">Dans la boîte</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">Une taie, sans oreiller.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Article de démonstration. Photos non contractuelles.</p>
  </div>
</div>'
                )
            )
        ),
        JSON_OBJECT(
            'slug', 'ceramic-mug',
            'category', 'desk',
            'name', '晨雾陶瓷杯',
            'keyword', '陶瓷杯，咖啡杯，桌面饮水杯',
            'intro', '晨间咖啡或工作间隙喝水，给桌面留一只顺眼的杯子。',
            'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27);overflow-wrap:break-word">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:28px">桌上总有一只顺手的杯子</h2>
      <div style="width:34px;height:2px;margin:13px 0;background-color:var(--shop-accent-text,#2d6150);border-radius:1px"><span> </span></div>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65">雾色杯身搭配简洁的轮廓。早餐桌上的一杯茶、工作间隙的一口水，都可以用它。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;width:100%;max-width:420px;margin:0 auto">
      <img src="__MX_IMAGE_BASE__/images/ceramic-mug.jpg" alt="晨雾陶瓷杯" style="display:block;width:100%;height:auto;border-radius:12px" />
    </div>
  </div>
  <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:21px;margin-top:23px;margin-bottom:11px">日常使用</h3>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px">
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">晨间一杯</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">配一只杯垫，放在早餐或办公桌固定的位置，伸手就能找到。</p>
    </div>
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">喝完顺手洗</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">及时清洗茶渍和咖啡渍，擦干杯底再收起。</p>
    </div>
  </div>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px;margin-top:14px">
    <div style="flex:1 1 230px;min-width:0;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:19px">演示规格</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">形式</strong>
        <span>带把杯</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">规格</strong>
        <span>默认规格</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">包装示例</strong>
        <span>陶瓷杯 1 只</span>
      </p>
    </div>
    <div style="flex:1 1 230px;min-width:0;padding:16px;border-radius:14px;background-color:var(--shop-promo-bg,#edf4ef)">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;color:var(--shop-promo-text,#28543e);font-size:19px">使用与保养</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:10px">避免冷热骤变和硬物碰擦。是否可以微波加热或放入洗碗机清洗，以实物说明为准。</p>
    </div>
  </div>
</div>',
            'price', 6900,
            'cost', 2900,
            'stock', 38,
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT(
                    'name', 'Morning Mist Ceramic Mug',
                    'introduction', 'A quiet piece for morning coffee or a sip of water at the desk.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Morning Mist Ceramic Mug</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">A quiet piece for morning coffee or a sip of water at the desk.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/ceramic-mug.jpg" alt="Morning Mist Ceramic Mug" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">In the box</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">One ceramic mug.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Demo item. Images are for display only.</p>
  </div>
</div>'
                ),
                'ja', JSON_OBJECT(
                    'name', '朝霧の陶器マグ',
                    'introduction', '朝のコーヒーや仕事の合間の一杯に、机に馴染むマグ。',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">朝霧の陶器マグ</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">朝のコーヒーや仕事の合間の一杯に、机に馴染むマグ。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/ceramic-mug.jpg" alt="朝霧の陶器マグ" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">セット内容</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">陶器のマグ 1 点。</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">展示用のサンプルです。画像はイメージです。</p>
  </div>
</div>'
                ),
                'fr', JSON_OBJECT(
                    'name', 'Tasse en céramique Brume du matin',
                    'introduction', 'Une tasse discrète pour le café du matin ou une pause au bureau.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Tasse en céramique Brume du matin</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Une tasse discrète pour le café du matin ou une pause au bureau.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/ceramic-mug.jpg" alt="Tasse en céramique Brume du matin" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">Dans la boîte</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">Une tasse en céramique.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Article de démonstration. Photos non contractuelles.</p>
  </div>
</div>'
                )
            )
        ),
        JSON_OBJECT(
            'slug', 'desk-tray',
            'category', 'desk',
            'name', '暖砂弧边托盘',
            'keyword', '桌面托盘，钥匙收纳，弧边托盘',
            'intro', '钥匙、耳机和小饰物回到同一个位置，桌面清爽一点。',
            'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27);overflow-wrap:break-word">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:28px">小物件有个落脚处</h2>
      <div style="width:34px;height:2px;margin:13px 0;background-color:var(--shop-accent-text,#2d6150);border-radius:1px"><span> </span></div>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65">用一道暖砂色弧边圈出随手收纳区。回家放钥匙，工作时搁耳机，桌面少一些散落。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;width:100%;max-width:420px;margin:0 auto">
      <img src="__MX_IMAGE_BASE__/images/desk-tray.jpg" alt="暖砂弧边托盘" style="display:block;width:100%;height:auto;border-radius:12px" />
    </div>
  </div>
  <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:21px;margin-top:23px;margin-bottom:11px">日常使用</h3>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px">
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">放在玄关</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">钥匙、门卡放在同一处，第二天出门不用找。</p>
    </div>
    <div style="flex:1 1 220px;min-width:0;padding:17px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h4 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:18px">留在书桌</h4>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:7px">偶尔摘下的饰品、小配件集中放，不占用桌面的大块空间。</p>
    </div>
  </div>
  <div style="display:flex;flex-wrap:wrap;align-items:stretch;gap:11px;margin-top:14px">
    <div style="flex:1 1 230px;min-width:0;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;font-size:19px">演示规格</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">形态</strong>
        <span>弧边小物托盘</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">用途</strong>
        <span>玄关或桌面随手收纳</span>
      </p>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;display:flex;flex-wrap:wrap;column-gap:10px;justify-content:space-between;padding:10px 0;border-bottom:1px solid var(--ui-Line,#e3e1d9)">
        <strong style="font-weight:600;color:var(--ui-TC,#292a27)">包装示例</strong>
        <span>托盘 1 只，不含摆件</span>
      </p>
    </div>
    <div style="flex:1 1 230px;min-width:0;padding:16px;border-radius:14px;background-color:var(--shop-promo-bg,#edf4ef)">
      <h3 style="margin:0;color:var(--ui-TC,#292a27);font-weight:650;line-height:1.35;color:var(--shop-promo-text,#28543e);font-size:19px">使用与保养</h3>
      <p style="margin:0;color:var(--ui-TC-1,#454743);font-size:16px;line-height:1.65;margin-top:10px">用柔软布料擦拭；留给干燥的小物件使用，不当作直接接触食品的餐具。</p>
    </div>
  </div>
</div>',
            'price', 10900,
            'cost', 5800,
            'stock', 22,
            'translations', JSON_OBJECT(
                'en', JSON_OBJECT(
                    'name', 'Warm Sand Catchall Tray',
                    'introduction', 'Give keys, earbuds and small accessories one place to land.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Warm Sand Catchall Tray</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Give keys, earbuds and small accessories one place to land.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/desk-tray.jpg" alt="Warm Sand Catchall Tray" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">In the box</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">One desk tray.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Demo item. Images are for display only.</p>
  </div>
</div>'
                ),
                'ja', JSON_OBJECT(
                    'name', '暖砂のラウンドトレー',
                    'introduction', '鍵やイヤホン、小さなアクセサリーの定位置に。',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">暖砂のラウンドトレー</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">鍵やイヤホン、小さなアクセサリーの定位置に。</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/desk-tray.jpg" alt="暖砂のラウンドトレー" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">セット内容</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">トレー 1 点。</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">展示用のサンプルです。画像はイメージです。</p>
  </div>
</div>'
                ),
                'fr', JSON_OBJECT(
                    'name', 'Vide-poches Sable chaud',
                    'introduction', 'Offrez aux clés, écouteurs et petits objets un endroit où les retrouver.',
                    'description', '<div style="box-sizing:border-box;max-width:920px;margin:0 auto;padding:4px 14px 22px;color:var(--ui-TC,#292a27)">
  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:20px;padding:16px;border-radius:18px;background-color:var(--ui-BG-2,#f4f3ee)">
    <div style="flex:1 1 248px;min-width:0;padding:7px 3px">
      <h2 style="margin:0;font-size:28px;line-height:1.3;color:var(--ui-TC,#292a27)">Vide-poches Sable chaud</h2>
      <p style="margin:12px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Offrez aux clés, écouteurs et petits objets un endroit où les retrouver.</p>
    </div>
    <div style="flex:1 1 290px;min-width:0;max-width:420px;margin:0 auto"><img src="__MX_IMAGE_BASE__/images/desk-tray.jpg" alt="Vide-poches Sable chaud" style="display:block;width:100%;height:auto;border-radius:14px" /></div>
  </div>
  <div style="margin-top:14px;padding:16px;background-color:var(--ui-BG,#fffefa);border:1px solid var(--ui-Line,#e3e1d9);border-radius:14px">
    <h3 style="margin:0;font-size:19px;color:var(--shop-accent-text,#2d6150)">Dans la boîte</h3>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65">Un vide-poches.</p>
    <p style="margin:8px 0 0;font-size:16px;line-height:1.65;color:var(--ui-TC-1,#454743)">Article de démonstration. Photos non contractuelles.</p>
  </div>
</div>'
                )
            )
        )
    );

    SELECT COUNT(*), MIN(id) INTO v_matching, v_brand_id FROM product_brand
    WHERE tenant_id = v_tenant AND creator = CONCAT(v_prefix, 'brand') AND deleted = b'0';
    IF v_replay THEN
        IF v_matching <> 1 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '演示品牌记录已移动或删除，本次未改动';
        END IF;
    ELSE
        IF EXISTS (SELECT 1 FROM product_brand WHERE tenant_id = v_tenant
                   AND name = v_brand_name AND deleted = b'0') THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '目标租户已有同名品牌；不会复用或覆盖';
        END IF;
        INSERT INTO product_brand (name, pic_url, sort, description, status, creator, updater, tenant_id, translations)
        VALUES (v_brand_name, CONCAT(v_base_url, '/images/category-desk.jpg'), 50,
                '暮雪日用商品目录演示品牌', 0, CONCAT(v_prefix, 'brand'), CONCAT(v_prefix, 'brand'), v_tenant,
                JSON_OBJECT('en', JSON_OBJECT('name', 'Muxue Daily (Demo)'),
                            'ja', JSON_OBJECT('name', '暮雪の日用品（デモ）'),
                            'fr', JSON_OBJECT('name', 'Quotidien Muxue (démo)')));
        SET v_brand_id = LAST_INSERT_ID();
        IF v_brand_id > 2147483647 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '品牌编号超出商品表支持的范围';
        END IF;
    END IF;

    SET v_i = 0;
    WHILE v_i < JSON_LENGTH(v_categories) DO
        SET v_row = JSON_EXTRACT(v_categories, CONCAT('$[', v_i, ']'));
        SET v_key = JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.slug')), v_name = JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.name')), v_leaf_name = JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.leaf'));
        SET v_image = CONCAT(v_base_url, '/images/category-', v_key, '.jpg');

        IF v_replay THEN
            SELECT COUNT(*), MIN(id) INTO v_matching, v_root_id FROM product_category
            WHERE tenant_id = v_tenant AND creator = CONCAT(v_prefix, 'root:', v_key)
                AND parent_id = 0 AND deleted = b'0';
            IF v_matching <> 1 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '演示一级分类结构已变化，本次未改动';
            END IF;
            SELECT COUNT(*) INTO v_matching FROM product_category
            WHERE tenant_id = v_tenant AND creator = CONCAT(v_prefix, 'leaf:', v_key)
                AND parent_id = v_root_id AND deleted = b'0';
            IF v_matching <> 1 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '演示二级分类结构已变化，本次未改动';
            END IF;
        ELSE
            IF EXISTS (SELECT 1 FROM product_category WHERE tenant_id = v_tenant
                       AND parent_id = 0 AND name = v_name AND deleted = b'0') THEN
                SET v_error = CONCAT('目标租户已有同名一级分类：', v_name, '；不会复用或覆盖');
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = v_error;
            END IF;
            INSERT INTO product_category (parent_id, name, pic_url, sort, status, creator, updater, tenant_id, translations)
            VALUES (0, v_name, v_image, 50 + 10 * v_i, 0, CONCAT(v_prefix, 'root:', v_key),
                    CONCAT(v_prefix, 'root:', v_key), v_tenant, JSON_EXTRACT(v_row, '$.translations'));
            SET v_root_id = LAST_INSERT_ID();

            INSERT INTO product_category (parent_id, name, pic_url, sort, status, creator, updater, tenant_id, translations)
            VALUES (v_root_id, v_leaf_name, v_image, 1, 0, CONCAT(v_prefix, 'leaf:', v_key),
                    CONCAT(v_prefix, 'leaf:', v_key), v_tenant, JSON_EXTRACT(v_row, '$.leafTranslations'));
        END IF;
        SET v_i = v_i + 1;
    END WHILE;

    SET v_i = 0;
    WHILE v_i < JSON_LENGTH(v_products) DO
        SET v_row = JSON_EXTRACT(v_products, CONCAT('$[', v_i, ']'));
        SET v_key = JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.slug')), v_category_key = JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.category')), v_name = JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.name'));
        SET v_image = CONCAT(v_base_url, '/images/', v_key, '.jpg');
        SET v_sku_code = CONCAT('MX-DEMO-V1-', UPPER(v_key));
        SELECT MIN(id) INTO v_leaf_id FROM product_category
        WHERE tenant_id = v_tenant AND creator = CONCAT(v_prefix, 'leaf:', v_category_key) AND deleted = b'0';

        IF v_replay THEN
            SELECT COUNT(*), MIN(id) INTO v_matching, v_spu_id FROM product_spu
            WHERE tenant_id = v_tenant AND creator = CONCAT(v_prefix, 'spu:', v_key)
                AND category_id = v_leaf_id AND brand_id = v_brand_id AND deleted = b'0';
            IF v_matching <> 1 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '演示商品已删除或换到其他分类/品牌，本次未改动';
            END IF;
            SELECT COUNT(*) INTO v_matching FROM product_sku
            WHERE tenant_id = v_tenant AND creator = CONCAT(v_prefix, 'sku:', v_key)
                AND spu_id = v_spu_id AND deleted = b'0';
            IF v_matching <> 1 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '演示商品的默认规格已删除，本次未改动';
            END IF;
        ELSE
            IF EXISTS (SELECT 1 FROM product_spu WHERE tenant_id = v_tenant AND name = v_name AND deleted = b'0')
                OR EXISTS (SELECT 1 FROM product_sku WHERE tenant_id = v_tenant AND bar_code = v_sku_code AND deleted = b'0') THEN
                SET v_error = CONCAT('目标租户已有同名商品或演示条码：', v_name, '；不会覆盖');
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = v_error;
            END IF;
            SET v_price = CAST(JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.price')) AS UNSIGNED);
            SET v_cost = CAST(JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.cost')) AS UNSIGNED);
            SET v_stock = CAST(JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.stock')) AS UNSIGNED);
            INSERT INTO product_spu (
                name, keyword, introduction, description, category_id, brand_id, pic_url, slider_pic_urls,
                sort, status, source_type, spec_type, price, market_price, cost_price, stock,
                delivery_types, delivery_template_id, give_integral, sub_commission_type,
                sales_count, virtual_sales_count, browse_count, creator, updater, tenant_id, translations
            ) VALUES (
                v_name, JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.keyword')), JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.intro')),
                REPLACE(JSON_UNQUOTE(JSON_EXTRACT(v_row, '$.description')), '__MX_IMAGE_BASE__', v_base_url), v_leaf_id, v_brand_id,
                v_image, JSON_ARRAY(v_image), 80 - v_i, 1, 0, b'0', v_price, v_price, v_cost, v_stock,
                '1', v_freight, 0, b'0', 0, 0, 0, CONCAT(v_prefix, 'spu:', v_key), CONCAT(v_prefix, 'spu:', v_key),
                v_tenant, CAST(REPLACE(JSON_EXTRACT(v_row, '$.translations'), '__MX_IMAGE_BASE__', v_base_url) AS JSON)
            );
            SET v_spu_id = LAST_INSERT_ID();

            INSERT INTO product_sku (
                spu_id, properties, price, market_price, cost_price, bar_code, pic_url, stock,
                first_brokerage_price, second_brokerage_price, sales_count, creator, updater, tenant_id
            ) VALUES (
                v_spu_id, JSON_ARRAY(JSON_OBJECT('propertyId', 0, 'propertyName', '默认', 'valueId', 0, 'valueName', '默认')),
                v_price, v_price, v_cost, v_sku_code, v_image, v_stock, 0, 0, 0,
                CONCAT(v_prefix, 'sku:', v_key), CONCAT(v_prefix, 'sku:', v_key), v_tenant
            );
        END IF;
        SET v_i = v_i + 1;
    END WHILE;

    COMMIT;
    DO RELEASE_LOCK(v_lock_name);
    SET v_locked = FALSE;
    SET @mx_demo_ok = 1;
    SET @mx_demo_note = IF(v_replay, '演示目录已存在；本次未改动', '演示目录导入完成：4 个主分类、8 件商品');
END$$
DELIMITER ;

-- 每次正常结束或业务冲突均清理本脚本临时存储过程。
CALL mx_mall_demo_daily_v1_4c36_import();
DROP PROCEDURE mx_mall_demo_daily_v1_4c36_import;

SELECT @mx_demo_note AS import_result;
SELECT p.id AS spu_id, s.id AS sku_id, SUBSTRING_INDEX(p.creator, ':', -1) AS asset_slug,
       p.name, p.price AS price_fen, p.stock, p.pic_url
FROM product_spu AS p
JOIN product_sku AS s
  ON s.spu_id = p.id AND s.tenant_id = p.tenant_id AND s.deleted = b'0'
    AND s.creator = CONCAT('mx.demo.daily.v1:sku:', SUBSTRING_INDEX(p.creator, ':', -1))
WHERE @mx_demo_ok = 1 AND p.tenant_id = @mx_demo_tenant_id AND p.deleted = b'0'
  AND p.creator LIKE 'mx.demo.daily.v1:spu:%'
ORDER BY p.sort DESC, p.id;

-- 明确令 CLI 在失败时返回非零；业务写入已由过程回滚。
CREATE TEMPORARY TABLE mx_mall_demo_daily_v1_4c36_result (
    ok TINYINT NOT NULL,
    CONSTRAINT ck_mx_demo_catalog_import CHECK (ok = 1)
);
INSERT INTO mx_mall_demo_daily_v1_4c36_result (ok) VALUES (IFNULL(@mx_demo_ok, 0));
DROP TEMPORARY TABLE mx_mall_demo_daily_v1_4c36_result;
