package cn.iocoder.yudao.module.product.service.sku;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuUpdateStockReqDTO;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuUpdateStockReqDTO.EventType;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuDO;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuStockLogDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.dal.mysql.sku.ProductSkuMapper;
import cn.iocoder.yudao.module.product.dal.mysql.sku.ProductSkuStockLogMapper;
import cn.iocoder.yudao.module.product.dal.mysql.spu.ProductSpuMapper;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.product.service.spu.ProductSpuService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductSkuTradeStockTest extends BaseMockitoUnitTest {

    @InjectMocks
    private ProductSkuServiceImpl service;
    @Mock
    private ProductSkuMapper skuMapper;
    @Mock
    private ProductSpuMapper spuMapper;
    @Mock
    private ProductSkuStockLogMapper logMapper;
    @Mock
    private ProductSpuService spuService;

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    void retryOfOrderDeductionDoesNotChangeStockAgain() {
        TenantContextHolder.setTenantId(7L);
        ProductSkuDO sku = ProductSkuDO.builder().id(21L).spuId(11L).stock(12).build();
        when(skuMapper.selectByIds(any())).thenReturn(List.of(sku));
        when(skuMapper.selectList(any())).thenReturn(List.of(sku));
        when(spuMapper.selectBatchIdsForUpdate(any())).thenReturn(List.of(
                new ProductSpuDO().setId(11L).setStatus(ProductSpuStatusEnum.ENABLE.getStatus())));
        when(skuMapper.updateStockDecr(21L, -3)).thenReturn(1);
        when(logMapper.selectOne(any())).thenReturn(null, new ProductSkuStockLogDO()
                .setSkuId(21L).setOrderId(31L).setDelta(-3));

        var request = new ProductSkuUpdateStockReqDTO(List.of(new ProductSkuUpdateStockReqDTO.Item()
                .setId(21L).setOrderItemId(41L).setIncrCount(-3)))
                .setEventType(EventType.ORDER_DEDUCT).setOrderId(31L).setOrderNo("ORDER-31");

        service.updateSkuStock(request);
        service.updateSkuStock(request);

        verify(skuMapper, times(1)).updateStockDecr(21L, -3);
        verify(logMapper, times(1)).insert(argThat((ProductSkuStockLogDO entry) ->
                entry.getOrderItemId().equals(41L) && entry.getEventKey().equals("41")
                        && entry.getStockBefore().equals(12) && entry.getStockAfter().equals(9)));
        verify(spuService, times(1)).updateSpuStock(eq(Map.of(11L, -3)));
    }
}
