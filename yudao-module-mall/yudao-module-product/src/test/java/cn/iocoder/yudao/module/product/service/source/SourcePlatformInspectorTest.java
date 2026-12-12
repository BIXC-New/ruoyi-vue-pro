package cn.iocoder.yudao.module.product.service.source;

import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourcePlatformDO;
import cn.iocoder.yudao.module.product.framework.source.ProductSourceFetcher;
import cn.iocoder.yudao.module.product.framework.source.ProductSourceFetcherFactory;
import cn.iocoder.yudao.module.product.framework.source.SupplyPlatform;
import cn.iocoder.yudao.module.product.framework.source.adapter.Alibaba1688ApiPayloadAdapter;
import cn.iocoder.yudao.module.product.framework.source.adapter.DefaultJsonProductApiPayloadAdapter;
import cn.iocoder.yudao.module.product.framework.source.adapter.ProductSourceApiPayloadAdapterFactory;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SourcePlatformInspectorTest {
    private final ProductSourceFetcher fetcher = mock(ProductSourceFetcher.class);
    private final SupplyPlatform.Catalog catalog = mock(SupplyPlatform.Catalog.class);
    private final SourcePlatformInspector inspector = new SourcePlatformInspector(
            new ProductSourceFetcherFactory(List.of(fetcher)),
            new ProductSourceApiPayloadAdapterFactory(List.of(
                    new DefaultJsonProductApiPayloadAdapter(), new Alibaba1688ApiPayloadAdapter())),
            List.of(catalog));

    @Test
    void detectsExpiredCredentialsAndDoesNotPromiseOfficialAccess() {
        ProductSourcePlatformDO platform = ProductSourcePlatformDO.builder().status(0).fetchMode(1)
                .baseUrl("https://example.org").platformCode("1688").accessToken("private-token")
                .tokenExpireTime(LocalDateTime.now().minusHours(1)).build();
        when(fetcher.supports("1688", 1)).thenReturn(true);
        var report = inspector.inspect(platform);
        assertEquals("alibaba_1688_api", report.adapter());
        assertEquals(2, report.warnings().size());
        assertFalse(report.toString().contains("private-token"));
        assertFalse(report.procurement());
        assertFalse(report.authorization());
        assertFalse(report.catalog());
        verify(fetcher, never()).fetch(any(), any());
    }

    @Test
    void customProviderOnlyEnablesItsOwnCapability() {
        when(fetcher.supports("store", 1)).thenReturn(true);
        when(catalog.supports("store")).thenReturn(true);
        var report = inspector.inspect(ProductSourcePlatformDO.builder()
                .platformCode("store").status(0).fetchMode(1).baseUrl("https://example.org")
                .extraConfig("{\"adapterCode\":\"missing\"}").appKey("private-key").build());
        assertNull(report.adapter());
        assertTrue(report.catalog());
        assertFalse(report.logistics());
        assertFalse(report.afterSale());
        assertFalse(report.warnings().isEmpty());
    }
}
