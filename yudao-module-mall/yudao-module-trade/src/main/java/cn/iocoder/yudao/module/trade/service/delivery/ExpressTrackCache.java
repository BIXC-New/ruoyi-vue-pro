package cn.iocoder.yudao.module.trade.service.delivery;

import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard;
import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.trade.dal.redis.RedisKeyConstants;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.ExpressClient.TrackSnapshot;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.dto.ExpressTrackRespDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.EXPRESS_API_QUERY_ERROR;

@Service
@Slf4j
public class ExpressTrackCache {

    private static final Duration EMPTY_TTL = Duration.ofMinutes(5);
    private static final Duration MOVING_TTL = Duration.ofHours(1);
    private static final Duration DELIVERED_TTL = Duration.ofDays(7);
    // Kept after both success and failure. A timed-out request may still be charged upstream.
    private static final Duration ADMISSION_TTL = Duration.ofMinutes(1);

    @Resource
    private StringRedisTemplate redis;
    @Resource
    private PaidApiGuard paidApiGuard;
    @org.springframework.beans.factory.annotation.Value("${yudao.tenant.enable:true}")
    private boolean multiTenant = true;

    public List<ExpressTrackRespDTO> get(String provider, String carrier, String waybill, String phone,
                                        Supplier<TrackSnapshot> fetch) {
        long tenant = multiTenant ? TenantContextHolder.getRequiredTenantId() : 0L;
        String key = key(tenant, provider, carrier, waybill, phone);
        Entry previous = null;
        try {
            previous = read(key);
            if (fresh(previous)) {
                return previous.tracks();
            }
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key + ":admission", "1", ADMISSION_TTL))) {
                return fallback(read(key), previous);
            }
            Entry latest = read(key);
            if (fresh(latest)) {
                return latest.tracks();
            }
            if (latest != null) {
                previous = latest;
            }
        } catch (DataAccessException ex) {
            log.warn("Express track cache unavailable; not querying provider");
            return fallback(previous, null);
        }

        TrackSnapshot snapshot;
        try {
            paidApiGuard.requireTracking(tenant, carrier, waybill);
            snapshot = fetch.get();
        } catch (RuntimeException ex) {
            log.warn("Express track provider temporarily unavailable");
            return fallback(previous, null);
        }
        if (snapshot == null || snapshot.tracks() == null) {
            return fallback(previous, null);
        }
        long now = System.currentTimeMillis();
        List<ExpressTrackRespDTO> tracks = snapshot.tracks();
        Duration ttl = tracks.isEmpty() ? EMPTY_TTL : snapshot.delivered() ? DELIVERED_TTL : MOVING_TTL;
        long staleUntil = now + ttl.plus(Duration.ofDays(1)).toMillis();
        if (tracks.isEmpty() && previous != null && previous.staleUntil() > now
                && !previous.tracks().isEmpty()) {
            // Keep previous events but retry an unexpectedly empty refresh later.
            tracks = previous.tracks();
            ttl = EMPTY_TTL;
            staleUntil = previous.staleUntil();
        }
        try {
            Entry entry = new Entry(Math.min(staleUntil, now + ttl.toMillis()), staleUntil, tracks);
            redis.opsForValue().set(key, JsonUtils.toJsonString(entry), Duration.ofMillis(staleUntil - now));
        } catch (DataAccessException ex) {
            log.warn("Express track cache write unavailable; holding admission cooldown");
        }
        return tracks;
    }

    private Entry read(String key) {
        String raw = redis.opsForValue().get(key);
        Entry entry = raw == null ? null : JsonUtils.parseObjectQuietly(raw, Entry.class);
        return entry != null && entry.tracks() != null && entry.staleUntil() > System.currentTimeMillis()
                ? entry : null;
    }

    private static List<ExpressTrackRespDTO> fallback(Entry latest, Entry previous) {
        Entry cached = latest != null ? latest : previous;
        if (cached != null) {
            return cached.tracks();
        }
        throw exception(EXPRESS_API_QUERY_ERROR);
    }

    private static boolean fresh(Entry entry) {
        return entry != null && entry.freshUntil() > System.currentTimeMillis();
    }

    static String key(long tenant, String provider, String carrier, String waybill, String phone) {
        return RedisKeyConstants.EXPRESS_TRACK + DigestUtil.sha256Hex(JsonUtils.toJsonString(Arrays.asList(
                tenant, provider, carrier.toLowerCase(Locale.ROOT), waybill, phone)));
    }

    record Entry(long freshUntil, long staleUntil, List<ExpressTrackRespDTO> tracks) {}
}
