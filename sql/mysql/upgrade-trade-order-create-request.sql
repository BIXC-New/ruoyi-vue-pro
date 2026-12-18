-- 部署下单接口前执行；新装 Docker Compose 时会自动加载。
CREATE TABLE IF NOT EXISTS trade_order_create_request (
    tenant_id BIGINT NOT NULL COMMENT '订单所属租户编号',
    user_id BIGINT NOT NULL COMMENT '下单会员编号',
    client_request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '客户端生成的下单请求 UUID；同租户、同会员内唯一',
    fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '下单意图的 SHA-256 摘要，用于识别同一请求号下的参数变化',
    order_id BIGINT NULL COMMENT '创建成功的交易订单编号；未完成时为空',
    pay_order_id BIGINT NULL COMMENT '交易订单关联的支付订单编号，可为空',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次接受该下单请求的时间',
    PRIMARY KEY (tenant_id, user_id, client_request_id)
) ENGINE=InnoDB;
