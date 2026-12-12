package cn.iocoder.yudao.module.product.service.source;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourcePlatformDO;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO;
import cn.iocoder.yudao.module.product.dal.mysql.source.ProductSourceTaskMapper;
import cn.iocoder.yudao.module.product.framework.source.ProductSourceFetcher;
import cn.iocoder.yudao.module.product.framework.source.ProductSourceFetcherFactory;
import cn.iocoder.yudao.module.product.framework.source.model.ProductSourceNormalizedProduct;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO.Status.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductSourceTaskServiceTest {
    private final ProductSourceTaskMapper tasks = mock(ProductSourceTaskMapper.class);
    private final ProductSourcePlatformService platforms = mock(ProductSourcePlatformService.class);
    private final ProductSourceFetcher fetcher = mock(ProductSourceFetcher.class);
    private final ProductSourceImportService importer = mock(ProductSourceImportService.class);
    private final ProductSourceTaskService service = new ProductSourceTaskService(tasks, platforms,
            new ProductSourceFetcherFactory(List.of(fetcher)), importer);
    private final ProductSourcePlatformDO platform = ProductSourcePlatformDO.builder()
            .id(7L).platformCode("generic").fetchMode(1).build();
    private final ProductSourceTaskDO item = new ProductSourceTaskDO();

    @BeforeEach
    void setup() {
        item.setPlatformId(7L);
        item.setPlatformCode("generic");
        item.setStatus(PENDING);
        item.setSource("item-1");
        when(tasks.selectById(9L)).thenReturn(item);
        when(platforms.validatePlatformEnabled(7L)).thenReturn(platform);
        when(fetcher.supports("generic", 1)).thenReturn(true);
        when(tasks.claim(eq(item), any())).thenReturn(true);
        when(tasks.finish(eq(item), any(), any(), any(), any())).thenReturn(true);
    }

    @Test
    void deduplicatesWithinBatch() {
        when(tasks.insert(any(ProductSourceTaskDO.class))).thenAnswer(call -> {
            ProductSourceTaskDO t = call.getArgument(0);
            t.setId(Long.valueOf(t.getSource()));
            return 1;
        });
        assertEquals(List.of(10L, 20L), service.create(7L, List.of("10", " 10 ", "20")));
    }

    @Test
    void snapshotIsReusableWithoutProviderPayloadOrRepeatedFetch() {
        when(fetcher.fetch(platform, "item-1")).thenReturn(ProductSourceNormalizedProduct.builder()
                .name("商品").rawSummary("private").build());
        assertTrue(service.run(9L));
        verifyNoInteractions(importer);
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(tasks).finish(eq(item), json.capture(), eq("商品"), eq(0), isNull());
        assertFalse(json.getValue().contains("private"));
        item.setStatus(READY);
        item.setSnapshot(json.getValue());
        service.preview(9L);
        verify(importer).buildPreview(eq(platform), argThat(p -> "商品".equals(p.getName())), eq(false));
        assertThrows(ServiceException.class, () -> service.run(9L));
        verify(fetcher, times(1)).fetch(platform, "item-1");
    }

    @Test
    void preventsConcurrentFetchAndStaleCompletion() {
        when(tasks.claim(eq(item), any())).thenReturn(false, true);
        assertThrows(ServiceException.class, () -> service.run(9L));
        verify(fetcher, never()).fetch(any(), any());
        when(tasks.finish(eq(item), any(), any(), any(), any())).thenReturn(false);
        assertThrows(ServiceException.class, () -> service.run(9L));
    }

    @Test
    void onlyExpiredRunningTaskCanBeReclaimed() {
        LocalDateTime start = LocalDateTime.now();
        item.setStatus(RUNNING);
        item.setStartedAt(start);
        assertFalse(item.canRun(start.plusSeconds(299)));
        assertTrue(item.canRun(start.plusMinutes(5)));
    }

    @Test
    void hidesProviderFailureAndAllowsRetry() {
        item.setStatus(FAILED);
        when(fetcher.fetch(platform, "item-1")).thenThrow(new IllegalStateException("sensitive"));
        assertFalse(service.run(9L));
        verify(tasks).finish(eq(item), isNull(), isNull(), isNull(), eq("采集异常，请检查配置后重试"));
    }

    @Test
    void missingTaskOrChangedPlatformCannotFetch() {
        assertThrows(ServiceException.class, () -> service.run(99L));
        item.setPlatformCode("changed");
        assertThrows(ServiceException.class, () -> service.run(9L));
        verify(fetcher, never()).fetch(any(), any());
    }
}
