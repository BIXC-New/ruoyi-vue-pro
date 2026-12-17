package cn.iocoder.yudao.module.infra.framework.quota;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaSource.Rule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.*;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

/** 独立表，显式绑定租户。仅无记录时采用部署上限；查询故障不得放行收费请求。 */
@Service
public class PaidQuotaService {
    private final JdbcTemplate db;
    private final boolean multiTenant;
    private final Map<String, Rule> rules = new LinkedHashMap<>();

    public PaidQuotaService(JdbcTemplate db, @Value("${yudao.tenant.enable:true}") boolean multiTenant,
                            List<PaidQuotaSource> sources) {
        this.db = db;
        this.multiTenant = multiTenant;
        for (PaidQuotaSource source : sources) {
            for (Rule rule : source.quotaRules()) {
                if (rule.hardLimit() < 1 || rules.putIfAbsent(rule.key(), rule) != null) {
                    throw new IllegalStateException("Invalid paid quota: " + rule.key());
                }
            }
        }
    }

    public record Entry(String key, String name, String unit, int limit, int hardLimit, long version) {}

    public long tenant() {
        if (!multiTenant) return 0;
        Long tenant = TenantContextHolder.getTenantId();
        if (tenant == null || tenant < 1 || TenantContextHolder.isIgnore()) throw exception(FORBIDDEN);
        return tenant;
    }

    private long admin() {
        var user = SecurityFrameworkUtils.getLoginUser();
        if (user == null || user.getId() == null || !UserTypeEnum.ADMIN.getValue().equals(user.getUserType())
                || SecurityFrameworkUtils.skipPermissionCheck()
                || multiTenant && (user.getTenantId() == null || tenant() != user.getTenantId())) {
            throw exception(FORBIDDEN);
        }
        return user.getId();
    }

    private Entry read(long tenant, String key) {
        Rule rule = rules.get(key);
        if (rule == null) throw exception(BAD_REQUEST);
        return db.query("SELECT quota_value, revision FROM infra_paid_quota WHERE tenant_id=? AND rule_key=?",
                rs -> {
                    boolean found = rs.next();
                    int value = found ? rs.getInt(1) : rule.hardLimit();
                    if (value < 1) throw exception(TOO_MANY_REQUESTS);
                    return new Entry(key, rule.name(), rule.unit(), Math.min(value, rule.hardLimit()),
                            rule.hardLimit(), found ? rs.getLong(2) : 0L);
                }, tenant, key);
    }

    public int limit(String key) {
        try {
            return read(tenant(), key).limit();
        } catch (DataAccessException ex) {
            throw exception(TOO_MANY_REQUESTS);
        }
    }

    public List<Entry> list() {
        admin();
        long scope = tenant();
        return rules.keySet().stream().map(key -> read(scope, key)).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(String key, int limit, long version) {
        long actor = admin();
        long tenant = tenant();
        Entry old = read(tenant, key);
        if (limit < 1 || limit > old.hardLimit()) throw exception(BAD_REQUEST);
        if (version != old.version()) throw exception(REPEATED_REQUESTS);
        try {
            if (version == 0) {
                db.update("INSERT INTO infra_paid_quota (tenant_id, rule_key, quota_value, revision) VALUES (?,?,?,1)",
                        tenant, key, limit);
            } else if (db.update("UPDATE infra_paid_quota SET quota_value=?, revision=revision+1 " +
                    "WHERE tenant_id=? AND rule_key=? AND revision=?", limit, tenant, key, version) != 1) {
                throw exception(REPEATED_REQUESTS);
            }
        } catch (DuplicateKeyException conflict) {
            throw exception(REPEATED_REQUESTS);
        }
        db.update("INSERT INTO infra_paid_quota_audit (tenant_id,rule_key,actor_id,old_value,new_value,revision) " +
                "VALUES (?,?,?,?,?,?)", tenant, key, actor, old.limit(), limit, version + 1);
    }
}
