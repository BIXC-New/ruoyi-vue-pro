-- 首次安装和升级均可执行；不给现有角色自动授权。业务额度和变更记录不得由通用配置接口写入。
CREATE TABLE IF NOT EXISTS infra_paid_quota (
    tenant_id BIGINT NOT NULL COMMENT '额度配置所属租户编号',
    rule_key VARCHAR(32) NOT NULL COMMENT '收费接口额度规则标识，决定计量单位与统计周期',
    quota_value INT NOT NULL COMMENT '租户配置的请求额度，不超过对应规则的部署上限' CHECK (quota_value > 0),
    revision BIGINT NOT NULL COMMENT '额度配置的乐观锁版本号，从 1 递增' CHECK (revision > 0),
    PRIMARY KEY (tenant_id, rule_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS infra_paid_quota_audit (
    tenant_id BIGINT NOT NULL COMMENT '额度变更所属租户编号',
    rule_key VARCHAR(32) NOT NULL COMMENT '本次变更对应的收费接口额度规则标识',
    actor_id BIGINT NOT NULL COMMENT '修改额度的管理员编号',
    old_value INT NOT NULL COMMENT '变更前的生效额度',
    new_value INT NOT NULL COMMENT '变更后的租户额度',
    revision BIGINT NOT NULL COMMENT '本次变更生效后的配置版本号',
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '额度变更记录写入时间',
    PRIMARY KEY (tenant_id, rule_key, revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO system_menu (name,permission,type,sort,parent_id,path,icon,component,component_name)
SELECT '收费接口额度','',2,88,id,'paid-quota','ep:odometer','system/paidQuota/index','SystemPaidQuota'
FROM system_menu
WHERE path='/system' AND parent_id=0 AND deleted=b'0'
AND NOT EXISTS (SELECT 1 FROM system_menu WHERE component='system/paidQuota/index' AND deleted=b'0')
ORDER BY id LIMIT 1;

INSERT INTO system_menu (name,permission,type,sort,parent_id)
SELECT action.title,action.perm,3,action.position_no,parent.id
FROM system_menu parent
CROSS JOIN (
    SELECT '查看额度' AS title,'system:paid-quota:query' AS perm,1 AS position_no
    UNION ALL SELECT '修改额度','system:paid-quota:update',2
) action
WHERE parent.component='system/paidQuota/index' AND parent.deleted=b'0'
AND NOT EXISTS (SELECT 1 FROM system_menu existing WHERE existing.permission=action.perm AND existing.deleted=b'0');
