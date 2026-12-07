CREATE TABLE `trade_mall_locale` (
    `tenant_id` BIGINT NOT NULL COMMENT '租户编号',
    `default_locale` VARCHAR(16) NOT NULL COMMENT '商城默认语言',
    PRIMARY KEY (`tenant_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '商城语言设置';
