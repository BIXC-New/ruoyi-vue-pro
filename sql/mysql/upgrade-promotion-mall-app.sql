CREATE TABLE IF NOT EXISTS promotion_mall_app (
 id bigint NOT NULL AUTO_INCREMENT, tenant_id bigint NOT NULL,
 name varchar(100) NOT NULL, app_key varchar(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 mini_app_id varchar(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 enabled boolean NOT NULL, decoration mediumtext NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_app_key(app_key), UNIQUE KEY uk_mini_app(mini_app_id),
 UNIQUE KEY uk_app_tenant(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS promotion_mall_app_page (
 id bigint NOT NULL AUTO_INCREMENT, tenant_id bigint NOT NULL, app_id bigint NOT NULL,
 name varchar(100) NOT NULL, page_key varchar(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 diy_page_id bigint NOT NULL, enabled boolean NOT NULL, snapshot mediumtext NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_mall_app_page(tenant_id,app_id,page_key),
 FOREIGN KEY(tenant_id,app_id) REFERENCES promotion_mall_app(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
