-- Add before the new checkout API is deployed. Also mounted by fresh Docker Compose installs.
CREATE TABLE IF NOT EXISTS trade_order_create_request (
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    client_request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    order_id BIGINT NULL,
    pay_order_id BIGINT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, user_id, client_request_id)
) ENGINE=InnoDB;
