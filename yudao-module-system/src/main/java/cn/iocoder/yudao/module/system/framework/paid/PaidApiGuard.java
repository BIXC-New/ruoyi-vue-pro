package cn.iocoder.yudao.module.system.framework.paid;

import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaService;

import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.framework.password.PasswordLoginLockProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.TOO_MANY_REQUESTS;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

/** 一次脚本同时检查、预占全部配额。Redis 不可用时不调用收费服务，避免失控扣费。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PaidApiGuard {
    private static final long MINUTE = 60_000L;
    private static final long HOUR = MINUTE * 60;
    private static final long DAY = HOUR * 24;
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
            for i,key in ipairs(KEYS) do
                if tonumber(redis.call('GET',key) or '0') + tonumber(ARGV[3*i]) > tonumber(ARGV[3*i-2]) then return 0 end
            end
            for i,key in ipairs(KEYS) do
                if redis.call('INCRBY',key,ARGV[3*i]) == tonumber(ARGV[3*i]) then redis.call('PEXPIRE',key,ARGV[3*i-1]) end
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final PaidQuotaService quotas;
    private final PaidApiProperties limits;
    private final PasswordLoginLockProperties proxyPolicy;

    public String source(HttpServletRequest request) {
        return TrustedClientIp.resolve(request, proxyPolicy.getTrustedProxies(), TOO_MANY_REQUESTS);
    }

    public boolean skipAuxiliaryIp() {
        return !limits.isAuxiliaryIpEnabled();
    }

    /** 授权用户的短信入口独立计数；可选的短期 IP 配额在前台和后台共用。 */
    public void requireRequest(HttpServletRequest request, PaidApi.Resource type) {
        int max = switch (type) {
            case SMS -> limits.getSmsIpMinute();
            case TRACKING -> limits.getTrackingIpMinute();
            default -> throw new IllegalArgumentException(type.name());
        };
        List<Budget> rules = new ArrayList<>();
        var user = SecurityFrameworkUtils.getLoginUser();
        if (user != null && type == PaidApi.Resource.SMS) {
            rules.add(new Budget("actor:" + TenantContextHolder.getTenantId() + ":" + user.getUserType()
                    + ":" + user.getId(), limits.getSmsUserHour(), HOUR));
        }
        if (!skipAuxiliaryIp()) {
            rules.add(new Budget("ip:" + DigestUtil.sha256Hex(source(request)), max, MINUTE));
        }
        if (!rules.isEmpty()) {
            reserve(type, rules.toArray(Budget[]::new));
        }
    }

    /** 发送前防并发竞争。验证码表跨租户共享，不能通过切换场景、租户或 IP 重置手机号额度。 */
    public void requireOtp(String mobile, Duration interval, int maximum) {
        String recipient = DigestUtil.sha256Hex(mobile.trim());
        reserve(PaidApi.Resource.SMS, new Budget("otp:cooldown:" + recipient, 1, interval.toMillis()),
                new Budget("otp:recipient:" + recipient, maximum, DAY));
    }

    /** 所有启用渠道和模板共用预算，先预占再发布异步事件；失败或超时不退还。 */
    public void requireSms(String mobile) {
        long tenant = quotas.tenant();
        String tenantKey = tenant == 0 ? "null" : Long.toString(tenant);
        reserve(PaidApi.Resource.SMS,
                new Budget("global", limits.getSmsGlobalDay(), DAY),
                new Budget("tenant:" + tenantKey, quotas.limit("sms"), DAY),
                new Budget("recipient:" + DigestUtil.sha256Hex(mobile.trim()), limits.getSmsRecipientDay(), DAY));
    }

    /** 仅真实刷新时调用，在订单归属、缓存和同单互斥检查之后执行。 */
    public void requireTracking(long tenant, String carrier, String waybill) {
        if (tenant != quotas.tenant()) {
            throw exception(TOO_MANY_REQUESTS);
        }
        String order = DigestUtil.sha256Hex(carrier.trim().toLowerCase(Locale.ROOT) + ":"
                + waybill.trim().toUpperCase(Locale.ROOT));
        var user = SecurityFrameworkUtils.getLoginUser();
        String actor = user == null ? "system" : user.getUserType() + ":" + user.getId();
        reserve(PaidApi.Resource.TRACKING,
                new Budget("global", limits.getTrackingGlobalDay(), DAY),
                new Budget("tenant:" + tenant, quotas.limit("tracking"), DAY),
                new Budget("waybill:" + tenant + ":" + order, limits.getTrackingWaybillHour(), HOUR),
                new Budget("actor:" + tenant + ":" + actor, limits.getTrackingUserHour(), HOUR));
    }

    public void reserve(PaidApi.Resource type, Budget... budgets) {
        // 每种资源同一哈希槽，可在 Redis Cluster 中使用单次脚本，不把手机号、单号或 IP 放入键中。
        String prefix = "paid:v1:{" + type.name() + "}:";
        List<String> keys = new ArrayList<>(budgets.length);
        List<String> args = new ArrayList<>(3 * budgets.length);
        String dailyRule = switch (type) {
            case LOCAL_DELIVERY -> "delivery";
            case ADDRESS_SUGGESTION -> "address";
            default -> null;
        };
        String dailyKey = dailyRule == null ? null : "tenant:day:" + quotas.tenant();
        boolean applied = false;
        for (Budget budget : budgets) {
            if (budget.cost() < 1 || budget.max() < 1 || keys.contains(prefix + budget.key()) || budget.millis() < 1) {
                throw exception(TOO_MANY_REQUESTS);
            }
            keys.add(prefix + budget.key());
            long max = budget.max();
            if (dailyKey != null && dailyKey.equals(budget.key())) {
                max = Math.min(max, quotas.limit(dailyRule));
                applied = true;
            }
            args.add(Long.toString(max));
            args.add(Long.toString(budget.millis()));
            args.add(Long.toString(budget.cost()));
        }
        if (dailyRule != null && !applied) {
            throw exception(TOO_MANY_REQUESTS);
        }
        try {
            if (Long.valueOf(1L).equals(redis.execute(RESERVE, keys, args.toArray()))) {
                return;
            }
        } catch (RuntimeException ex) {
            log.warn("Paid API guard unavailable: {} {}", type, ex.getClass().getSimpleName());
        }
        throw exception(TOO_MANY_REQUESTS);
    }

    public record Budget(String key, long max, long millis, long cost) {
        public Budget(String key, long max, long millis) {
            this(key, max, millis, 1);
        }
    }
}
