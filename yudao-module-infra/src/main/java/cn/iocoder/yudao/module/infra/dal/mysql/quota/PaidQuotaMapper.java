package cn.iocoder.yudao.module.infra.dal.mysql.quota;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 收费接口租户额度、乐观锁版本与变更审计 Mapper。
 */
@Repository
@RequiredArgsConstructor
public class PaidQuotaMapper {

    private final JdbcTemplate jdbcTemplate;

    public QuotaRow selectByTenantAndRule(long tenantId, String ruleKey) {
        return jdbcTemplate.query("SELECT quota_value, revision FROM infra_paid_quota WHERE tenant_id=? AND rule_key=?",
                rs -> rs.next() ? new QuotaRow(rs.getInt(1), rs.getLong(2)) : null, tenantId, ruleKey);
    }

    public void insert(long tenantId, String ruleKey, int quota) {
        jdbcTemplate.update("INSERT INTO infra_paid_quota (tenant_id, rule_key, quota_value, revision) VALUES (?,?,?,1)",
                tenantId, ruleKey, quota);
    }

    public int updateByRevision(long tenantId, String ruleKey, int quota, long revision) {
        return jdbcTemplate.update("UPDATE infra_paid_quota SET quota_value=?, revision=revision+1 " +
                    "WHERE tenant_id=? AND rule_key=? AND revision=?", quota, tenantId, ruleKey, revision);
    }

    public void insertAudit(long tenantId, String ruleKey, long actorId, int oldValue, int newValue, long revision) {
        jdbcTemplate.update("INSERT INTO infra_paid_quota_audit (tenant_id,rule_key,actor_id,old_value,new_value,revision) " +
                "VALUES (?,?,?,?,?,?)", tenantId, ruleKey, actorId, oldValue, newValue, revision);
    }

    public record QuotaRow(int quota, long revision) {
    }

}
