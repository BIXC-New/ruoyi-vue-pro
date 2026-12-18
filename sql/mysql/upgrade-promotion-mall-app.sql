CREATE TABLE IF NOT EXISTS promotion_mall_app (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '商城应用编号',
    tenant_id BIGINT NOT NULL COMMENT '商城应用所属租户编号',
    name VARCHAR(100) NOT NULL COMMENT '商城应用名称',
    app_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '全局唯一的公开应用路由标识，不用于鉴权',
    mini_app_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '已登记的小程序 AppID；非小程序入口可为空',
    enabled BOOLEAN NOT NULL COMMENT '是否启用商城应用',
    decoration MEDIUMTEXT NULL COMMENT '已发布的应用装修快照 JSON；未发布时为空',
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_key (app_key),
    UNIQUE KEY uk_mini_app (mini_app_id),
    UNIQUE KEY uk_app_tenant (tenant_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS promotion_mall_app_page (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '独立页面编号',
    tenant_id BIGINT NOT NULL COMMENT '页面所属租户编号',
    app_id BIGINT NOT NULL COMMENT '页面所属商城应用编号',
    name VARCHAR(100) NOT NULL COMMENT '独立页面名称',
    page_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '当前商城应用内唯一的公开页面标识',
    diy_page_id BIGINT NOT NULL COMMENT '用于发布的页面装修源记录编号',
    enabled BOOLEAN NOT NULL COMMENT '是否启用独立页面',
    snapshot MEDIUMTEXT NULL COMMENT '已发布的独立页面快照 JSON；未发布时为空',
    PRIMARY KEY (id),
    UNIQUE KEY uk_mall_app_page (tenant_id, app_id, page_key),
    FOREIGN KEY (tenant_id, app_id) REFERENCES promotion_mall_app (tenant_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
