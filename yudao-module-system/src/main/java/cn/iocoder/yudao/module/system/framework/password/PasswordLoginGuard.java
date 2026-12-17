package cn.iocoder.yudao.module.system.framework.password;

import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import com.google.common.net.InetAddresses;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

/** 管理员和会员共用密码登录防护。IP 节流独立于账号锁，换 IP 不能重置账号的错误次数。 */
@Service
@Slf4j
public class PasswordLoginGuard {

    private static final String PREFIX = "auth:password-login:v1:";
    private static final DefaultRedisScript<Long> ACCOUNT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> IP = new DefaultRedisScript<>(
            "local n=redis.call('INCR',KEYS[1]); if n==1 then redis.call('EXPIRE',KEYS[1],60) end; return n",
            Long.class);

    static {
        ACCOUNT.setLocation(new ClassPathResource("redis/password-login.lua"));
        ACCOUNT.setResultType(Long.class);
    }

    private final StringRedisTemplate redis;
    private final PasswordLoginLockProperties policy;
    private final boolean tenantEnabled;
    private final PasswordEncoder encoder;
    private final String dummyHash;

    public PasswordLoginGuard(StringRedisTemplate redis, PasswordLoginLockProperties policy,
                              @Value("${yudao.tenant.enable:true}") boolean tenantEnabled,
                              PasswordEncoder encoder) {
        policy.validate();
        this.redis = redis;
        this.policy = policy;
        this.tenantEnabled = tenantEnabled;
        this.encoder = encoder;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    /** 验证码通过后、查询账号前调用。不接受任意客户端自报的转发链。 */
    public void requireSource(ErrorCode denied) {
        HttpServletRequest request = ServletUtils.getRequest();
        if (request == null || request.getRemoteAddr() == null) {
            throw exception(denied);
        }
        String ip = request.getRemoteAddr();
        if (policy.getTrustedProxies().contains(ip)) {
            String realIp = request.getHeader("X-Real-IP");
            if (realIp == null || !InetAddresses.isInetAddress(realIp)) {
                throw exception(denied);
            }
            ip = InetAddresses.toAddrString(InetAddresses.forString(realIp));
        }
        if (execute(IP, PREFIX + "ip:" + DigestUtil.sha256Hex(ip), denied) > policy.getIpPerMinute()) {
            throw exception(denied);
        }
    }

    /** 以数据库主键归并同一账号的不同拼写。未知账号使用隔离的影子桶，不影响日后注册的账号。 */
    public String begin(UserTypeEnum scope, Long id, String login, ErrorCode denied) {
        Long tenant = TenantContextHolder.getTenantId();
        if (tenantEnabled && (tenant == null || TenantContextHolder.isIgnore())) {
            throw exception(denied);
        }
        String identity = id == null ? "unknown:" + login.trim().toLowerCase(Locale.ROOT) : "uid:" + id;
        String key = PREFIX + scope.name() + ":" + (tenantEnabled ? tenant.toString() : "single")
                + ":" + DigestUtil.sha256Hex(identity);
        requireUnlocked(key, "check", denied);
        return key;
    }

    public void fail(String key, ErrorCode denied) {
        transition(key, "fail", denied);
    }

    /** 与失败操作线性化，锁定后才完成的密码校验既不能清锁，也不能签发令牌。 */
    public void succeed(String key, ErrorCode denied) {
        requireUnlocked(key, "success", denied);
    }

    /** 不存在的账号也执行同成本的密码散列比对，结果绝不能用于登录。 */
    public void verifyDummy(String password) {
        encoder.matches(password, dummyHash);
    }

    private void requireUnlocked(String key, String operation, ErrorCode denied) {
        if (transition(key, operation, denied) != 0L) {
            throw exception(denied);
        }
    }

    private long transition(String key, String operation, ErrorCode denied) {
        return execute(ACCOUNT, key, denied, operation, Long.toString(policy.getWindow().toMillis()),
                Long.toString(policy.getResetAfter().toMillis()), Integer.toString(policy.getFirstThreshold()),
                Integer.toString(policy.getRepeatThreshold()), Long.toString(policy.getFirstLock().toMillis()),
                Long.toString(policy.getSecondLock().toMillis()), Long.toString(policy.getMaxLock().toMillis()));
    }

    private long execute(DefaultRedisScript<Long> script, String key, ErrorCode denied, String... args) {
        try {
            Long result = redis.execute(script, List.of(key), (Object[]) args);
            if (result != null && result >= 0) {
                return result;
            }
        } catch (RuntimeException ex) {
            // 不记录原始命令、账号、密码、IP 或 Redis 连接信息。
            log.warn("Password login protection unavailable: {}", ex.getClass().getSimpleName());
        }
        throw exception(denied);
    }
}
