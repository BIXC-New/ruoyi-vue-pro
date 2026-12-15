package cn.iocoder.yudao.module.trade.service.price;

import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.promotion.api.discount.DiscountActivityApi;
import cn.iocoder.yudao.module.promotion.api.reward.RewardActivityApi;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeProductSettlementRespVO;
import cn.iocoder.yudao.module.trade.service.price.calculator.TradeDiscountActivityPriceCalculator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TradeProductQuoteVisibilityTest {

    @Mock
    private ProductSpuApi productSpuApi;
    @Mock
    private ProductSkuApi productSkuApi;
    @Mock
    private RewardActivityApi rewardActivityApi;
    @Mock
    private DiscountActivityApi discountActivityApi;
    @Mock
    private TradeDiscountActivityPriceCalculator discountActivityPriceCalculator;
    @InjectMocks
    private TradePriceServiceImpl service;

    @Test
    void filtersUnpublishedProductsBeforeFetchingPrices() {
        List<Long> requested = List.of(3L, 2L, 1L, 3L, 4L);
        when(productSpuApi.getSpuList(requested)).thenReturn(List.of(
                product(1L, ProductSpuStatusEnum.ENABLE),
                product(2L, ProductSpuStatusEnum.DISABLE),
                product(3L, ProductSpuStatusEnum.ENABLE)));
        List<Long> expected = List.of(3L, 1L);
        assertEquals(expected, service.calculateProductPrice(null, requested).stream()
                .map(AppTradeProductSettlementRespVO::getSpuId).toList());
        verify(productSkuApi).getSkuListBySpuId(expected);
        verify(rewardActivityApi).getMatchRewardActivityListBySpuIds(expected);
    }

    @Test
    void skipsPriceLookupsWhenNoProductIsPublished() {
        List<Long> requested = List.of(2L);
        when(productSpuApi.getSpuList(requested)).thenReturn(List.of(product(2L, ProductSpuStatusEnum.DISABLE)));
        assertEquals(List.of(), service.calculateProductPrice(null, requested));
        verifyNoInteractions(productSkuApi, discountActivityApi, rewardActivityApi, discountActivityPriceCalculator);
    }

    private static ProductSpuRespDTO product(Long id, ProductSpuStatusEnum status) {
        ProductSpuRespDTO dto = new ProductSpuRespDTO();
        dto.setId(id);
        dto.setStatus(status.getStatus());
        return dto;
    }
}
