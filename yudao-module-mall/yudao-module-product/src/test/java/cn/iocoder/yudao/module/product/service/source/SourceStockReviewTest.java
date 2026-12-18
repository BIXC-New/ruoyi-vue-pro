package cn.iocoder.yudao.module.product.service.source;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.*;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuDO;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourcePlatformDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.dal.mysql.spu.ProductSpuMapper;
import cn.iocoder.yudao.module.product.framework.source.ProductSourceFetcher;
import cn.iocoder.yudao.module.product.framework.source.ProductSourceFetcherFactory;
import cn.iocoder.yudao.module.product.framework.source.model.ProductSourceNormalizedProduct;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuService;
import cn.iocoder.yudao.module.product.service.spu.ProductSpuServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SourceStockReviewTest {
    @Mock
    ProductSourcePlatformService platformService;
    @Mock
    ProductSourceFetcherFactory fetcherFactory;
    @Mock
    ProductSourceFetcher fetcher;
    @Mock
    ProductSpuMapper productSpuMapper;
    @Mock
    ProductSkuService productSkuService;
    @InjectMocks
    ProductSourceImportServiceImpl importer;
    @InjectMocks
    ProductSpuServiceImpl products;

    @Test
    void previewIsNotAReceipt() {
        var platform = new ProductSourcePlatformDO().setId(3L);
        when(platformService.validatePlatformEnabled(3L)).thenReturn(platform);
        when(fetcherFactory.getFetcher(platform)).thenReturn(fetcher);
        when(productSpuMapper.selectFirstBySourceProductId("42")).thenReturn(new ProductSpuDO().setId(4L));
        var product = ProductSourceNormalizedProduct.builder().name("sample").sourceProductId("42")
                .skus(Arrays.asList(null, 0, 12, -1).stream()
                        .map(stock -> ProductSourceNormalizedProduct.SkuItem.builder().stock(stock).build()).toList()).build();
        when(fetcher.fetch(platform, "42")).thenReturn(product, ProductSourceNormalizedProduct.builder().name("empty").build());
        var request = new ProductSpuImportReqVO().setPlatformId(3L).setSourceUrl("42");
        var preview = importer.importPreview(request);
        assertEquals(4L, preview.getDuplicateSpuId());
        assertEquals(Arrays.asList(null, 0, 12, null), preview.getSourceStockSnapshot());
        assertTrue(preview.getSkus().stream().allMatch(s -> s.getStock() == 0));
        var empty = importer.importPreview(request);
        assertNull(empty.getSourceStockSnapshot().get(0));
        assertEquals(0, empty.getSkus().get(0).getStock());
    }

    @Test
    void requireLocalQuantityAndIndividualListing() {
        var spu = new ProductSpuDO().setId(5L).setSourceType(1).setStock(0).setStatus(0);
        when(productSpuMapper.selectBatchIdsForUpdate(List.of(5L))).thenReturn(List.of(spu));
        var single = new ProductSpuUpdateStatusReqVO().setId(5L).setStatus(1);
        assertThrows(ServiceException.class, () -> products.updateSpuStatus(single));
        spu.setStock(2);
        var batch = new ProductSpuBatchUpdateStatusReqVO().setIds(List.of(5L)).setStatus(1);
        assertThrows(ServiceException.class, () -> products.batchUpdateSpuStatus(batch));
        verify(productSpuMapper, never()).updateStatus(5L, 1);
        when(productSkuService.getSkuListBySpuId(5L)).thenReturn(List.of(new ProductSkuDO().setStock(2).setPrice(50)));
        assertThrows(ServiceException.class, () -> products.updateSpuStatus(single));
        single.setConfirmedLocalStock(100);
        assertThrows(ServiceException.class, () -> products.updateSpuStatus(single));
        single.setConfirmedLocalStock(2);
        products.updateSpuStatus(single);
        verify(productSpuMapper).updateStatus(5L, 1);
    }
}
