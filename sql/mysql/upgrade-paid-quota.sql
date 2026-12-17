-- 首次安装和升级均可执行；不给现有角色自动授权。业务额度和变更记录不得由通用配置接口写入。
CREATE TABLE IF NOT EXISTS infra_paid_quota (
    tenant_id BIGINT NOT NULL,
    rule_key VARCHAR(32) NOT NULL,
    quota_value INT NOT NULL CHECK (quota_value > 0),
    revision BIGINT NOT NULL CHECK (revision > 0),
    PRIMARY KEY (tenant_id, rule_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS infra_paid_quota_audit (
    tenant_id BIGINT NOT NULL,
    rule_key VARCHAR(32) NOT NULL,
    actor_id BIGINT NOT NULL,
    old_value INT NOT NULL,
    new_value INT NOT NULL,
    revision BIGINT NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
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
