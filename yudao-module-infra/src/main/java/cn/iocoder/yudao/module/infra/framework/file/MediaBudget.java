package cn.iocoder.yudao.module.infra.framework.file;

import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaService;

import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.*;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUser;

/** 仅在进入收费路径前预扣。先检查所有维度再计数，不因拒绝、重试延长窗口；Redis 不可用时不放行。 */
@Component
@RequiredArgsConstructor
public class MediaBudget {
    private final StringRedisTemplate redis;
    private final PaidQuotaService quotas;
    @Value("${yudao.tenant.enable:true}")
    private boolean multiTenant = true;
    private static final long MIB = 1L << 20;
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
            for i,key in ipairs(KEYS) do
              local n = (i-1)*3
              if tonumber(redis.call('GET',key) or '0') + tonumber(ARGV[n+1]) > tonumber(ARGV[n+2]) then
                return 0
              end
            end
            for i,key in ipairs(KEYS) do
              local n = (i-1)*3
              if redis.call('INCRBY',key,ARGV[n+1]) == tonumber(ARGV[n+1]) then
                redis.call('EXPIRE',key,ARGV[n+3])
              end
            end
            return 1
            """, Long.class);

    public void upload(long bytes) {
        String tenant = tenant();
        String member = tenant + ":member:" + account(UserTypeEnum.MEMBER);
        if (bytes <= 0 || bytes > 8 * MIB) {
            throw exception(BAD_REQUEST);
        }
        reserve("upload", new Limit(member, 1, 20, 60),
                new Limit(member + ":bytes", bytes, 100 * MIB, 86400),
                new Limit(tenant, 1, 300, 60),
                new Limit(tenant + ":bytes", bytes, quotas.limit("upload") * MIB, 86400));
    }

    public void adminPresign() {
        String tenant = tenant();
        reserve("admin-sign", new Limit(tenant + ":admin:" + account(UserTypeEnum.ADMIN), 1, 120, 60),
                new Limit(tenant, 1, quotas.limit("presign"), 60));
    }

    public void legacyQr(String scene) {
        String tenant = tenant();
        boolean anonymous = getLoginUser() == null;
        String actor = anonymous ? ":guest" : ":member:" + account(UserTypeEnum.MEMBER);
        reserve("qr", new Limit(tenant + actor, 1, anonymous ? 30 : 10, 60),
                new Limit(tenant + ":scene:" + DigestUtil.sha256Hex(scene), 1, 5, 60),
                new Limit(tenant, 1, 120, 60),
                new Limit(tenant + ":day", 1, quotas.limit("qr"), 86400),
                new Limit("provider", 1, 10000, 86400));
    }

    private String tenant() {
        if (!multiTenant) {
            return "single";
        }
        Long id = TenantContextHolder.getTenantId();
        if (id == null || TenantContextHolder.isIgnore()) {
            throw exception(FORBIDDEN);
        }
        return "tenant:" + id;
    }

    private static Long account(UserTypeEnum type) {
        LoginUser user = getLoginUser();
        if (user == null || user.getId() == null || !type.getValue().equals(user.getUserType())) {
            throw exception(FORBIDDEN);
        }
        return user.getId();
    }

    private record Limit(String key, long units, long max, int seconds) {}

    private void reserve(String resource, Limit... limits) {
        List<String> keys = new ArrayList<>();
        List<String> args = new ArrayList<>();
        for (Limit limit : limits) {
            keys.add("media:v1:{" + resource + "}:" + limit.key());
            args.add(Long.toString(limit.units()));
            args.add(Long.toString(limit.max()));
            args.add(Integer.toString(limit.seconds()));
        }
        if (!Long.valueOf(1).equals(redis.execute(RESERVE, keys, args.toArray()))) {
            throw exception(TOO_MANY_REQUESTS);
        }
    }
}
