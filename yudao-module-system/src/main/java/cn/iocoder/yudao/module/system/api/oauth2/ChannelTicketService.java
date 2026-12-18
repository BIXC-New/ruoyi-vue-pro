package cn.iocoder.yudao.module.system.api.oauth2;

import cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.dto.OAuth2AccessTokenCheckRespDTO;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2AccessTokenDO;
import cn.iocoder.yudao.module.system.dal.mysql.oauth2.OAuth2AccessTokenMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

@Service
@RequiredArgsConstructor
public class ChannelTicketService implements ChannelTicketApi {
    private static final Duration HANDSHAKE_TTL = Duration.ofSeconds(45);
    private static final Duration REPORT_TTL = Duration.ofMinutes(5);
    private static final org.springframework.data.redis.core.script.DefaultRedisScript<Long> BUDGET =
            new org.springframework.data.redis.core.script.DefaultRedisScript<>(
                    "local n=redis.call('INCR',KEYS[1]); if n==1 then redis.call('EXPIRE',KEYS[1],60) end; return n", Long.class);
    private final OAuth2AccessTokenMapper sessions;
    private final StringRedisTemplate redis;
    public record Binding(Long session, Long tenant, Long user, Integer type) {}

    @Override
    public String issue(Audience audience, Long session, Long tenant, Long user, Integer type) {
        if (audience == null || (audience.report() && !UserTypeEnum.ADMIN.getValue().equals(type))
                || !active(session, tenant, user, type)) {
            throw exception(FORBIDDEN);
        }
        Long count = redis.execute(BUDGET, java.util.List.of("transport:budget:v1:" + tenant + ":" + type + ":" + user));
        if (count == null || count > 30) {
            throw exception(cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.TOO_MANY_REQUESTS);
        }
        String ticket = UUID.randomUUID().toString().replace("-", "");
        redis.opsForValue().set(key(audience, ticket), JsonUtils.toJsonString(new Binding(session, tenant, user, type)),
                audience.report() ? REPORT_TTL : HANDSHAKE_TTL);
        return ticket;
    }

    @Override
    public OAuth2AccessTokenCheckRespDTO redeem(Audience audience, String ticket) {
        if (audience == null || ticket == null || !ticket.matches("[0-9a-f]{32}")) {
            return null;
        }
        String key = key(audience, ticket);
        // WS/SSE handshake tickets are single-use across all replicas. A report must reuse its
        // own grant for its nested assets; it never authorizes OAuth or another report engine.
        String stored = audience.report() ? redis.opsForValue().get(key) : redis.opsForValue().getAndDelete(key);
        if (stored == null) {
            return null;
        }
        Binding b = JsonUtils.parseObject(stored, Binding.class);
        if (b == null || b.session() == null || b.user() == null || b.type() == null) {
            return null;
        }
        OAuth2AccessTokenDO row = sessions.selectLiveSession(b.session(), b.tenant(), b.user(), b.type());
        return row == null ? null : BeanUtils.toBean(row, OAuth2AccessTokenCheckRespDTO.class).setSessionId(row.getId());
    }

    @Override
    public boolean active(Long session, Long tenant, Long user, Integer type) {
        return session != null && user != null && type != null && sessions.selectLiveSession(session, tenant, user, type) != null;
    }

    private static String key(Audience audience, String token) {
        return "transport:ticket:v1:" + audience.name() + ":" + token;
    }
}
