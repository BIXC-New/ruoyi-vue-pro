package cn.iocoder.yudao.module.trade.service.delivery;

import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.ExpressClient.TrackSnapshot;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.dto.ExpressTrackRespDTO;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExpressTrackCacheTest {

    private static final List<ExpressTrackRespDTO> TRACKS =
            List.of(new ExpressTrackRespDTO().setTime(LocalDateTime.of(2026, 1, 1, 0, 0)).setContent("test track"));
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);
    private final Map<String, String> values = new ConcurrentHashMap<>();
    private final ExpressTrackCache cache = new ExpressTrackCache();
    private final PaidApiGuard paidApiGuard = mock(PaidApiGuard.class);

    ExpressTrackCacheTest() {
        ReflectionTestUtils.setField(cache, "redis", redis);
        ReflectionTestUtils.setField(cache, "paidApiGuard", paidApiGuard);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(anyString())).thenAnswer(call -> values.get(call.getArgument(0)));
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenAnswer(call -> values.putIfAbsent(call.getArgument(0), call.getArgument(1)) == null);
        doAnswer(call -> values.put(call.getArgument(0), call.getArgument(1)))
                .when(ops).set(anyString(), anyString(), any(Duration.class));
    }

    private List<ExpressTrackRespDTO> get(long tenant, Supplier<TrackSnapshot> provider) {
        TenantContextHolder.setTenantId(tenant);
        try {
            return cache.get("test-provider", "SF", "synthetic-waybill", "00000000000", provider);
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    void singleTenantDoesNotRequireHeader() {
        TenantContextHolder.clear();
        ReflectionTestUtils.setField(cache, "multiTenant", false);
        assertEquals(TRACKS, cache.get("test-provider", "SF", "single", "00000000000",
                () -> new TrackSnapshot(TRACKS, false)));
        verify(paidApiGuard).requireTracking(0L, "SF", "single");
    }

    @Test
    void concurrentMissOnlyChargesOnceAndWarmReadReusesResult() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        Supplier<TrackSnapshot> provider = () -> {
            calls.incrementAndGet();
            entered.countDown();
            assertDoesNotThrow(() -> assertTrue(release.await(3, TimeUnit.SECONDS)));
            return new TrackSnapshot(TRACKS, false);
        };
        try {
            Future<List<ExpressTrackRespDTO>> first = pool.submit(() -> get(1, provider));
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            pool.submit(() -> assertThrows(ServiceException.class, () -> get(1, provider))).get(3, TimeUnit.SECONDS);
            release.countDown();
            assertEquals(TRACKS, first.get(3, TimeUnit.SECONDS));
            assertEquals(TRACKS, get(1, provider));
            assertEquals(1, calls.get());
            verify(paidApiGuard, times(1)).requireTracking(anyLong(), anyString(), anyString());
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void statusOnlyAndCacheExpiryDoNotLeakTenantOrPhone() {
        String key = ExpressTrackCache.key(1, "test-provider", "sf", "synthetic-waybill", "00000000000");
        assertFalse(key.contains("00000000000"));
        assertNotEquals(key, ExpressTrackCache.key(2, "test-provider", "sf", "synthetic-waybill", "00000000000"));
        assertNotEquals(key, ExpressTrackCache.key(1, "other-provider", "sf", "synthetic-waybill", "00000000000"));
        get(1, () -> new TrackSnapshot(TRACKS, true));
        verify(ops).set(eq(key), anyString(), eq(Duration.ofDays(8)));
        get(2, () -> new TrackSnapshot(List.of(), false));
        verify(ops).set(anyString(), anyString(), eq(Duration.ofDays(1).plusMinutes(5)));
    }

    @Test
    void staleCacheSurvivesProviderFailureAndRedisOutageDoesNotCallProvider() {
        String key = ExpressTrackCache.key(1, "test-provider", "sf", "synthetic-waybill", "00000000000");
        values.put(key, JsonUtils.toJsonString(new ExpressTrackCache.Entry(0, System.currentTimeMillis() + 60_000, TRACKS)));
        assertEquals(TRACKS, get(1, () -> {
            throw new IllegalStateException("fake timeout");
        }));
        assertEquals(TRACKS, get(1, () -> fail("cooldown must prevent a second call")));
        when(ops.get(anyString())).thenThrow(new DataAccessResourceFailureException("fake outage"));
        assertThrows(ServiceException.class, () -> get(2, () -> fail("Redis error must not fall through")));
    }

    @Test
    void budgetDeniedUsesStaleAndNeverCallsProvider() {
        doThrow(new ServiceException(429, "limited")).when(paidApiGuard)
                .requireTracking(anyLong(), anyString(), anyString());
        String key = ExpressTrackCache.key(1, "test-provider", "sf", "synthetic-waybill", "00000000000");
        values.put(key, JsonUtils.toJsonString(new ExpressTrackCache.Entry(0, System.currentTimeMillis() + 60_000, TRACKS)));
        assertEquals(TRACKS, get(1, () -> fail("denied")));
        assertThrows(ServiceException.class, () -> get(2, () -> fail("denied")));
    }
}
