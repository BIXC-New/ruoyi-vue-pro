package cn.iocoder.yudao.module.product.controller.app.spu;

import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuRespVO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.product.service.spu.ProductSpuService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AppProductSpuVisibilityTest {

    @Test
    void returnsOnlyPublishedProducts() {
        AppProductSpuController controller = new AppProductSpuController();
        ProductSpuService service = mock(ProductSpuService.class);
        ReflectionTestUtils.setField(controller, "productSpuService", service);
        Set<Long> ids = Set.of(1L, 2L, 3L, 4L);
        when(service.getSpuList(ids)).thenReturn(List.of(
                product(1L, ProductSpuStatusEnum.ENABLE),
                product(2L, ProductSpuStatusEnum.DISABLE),
                product(3L, ProductSpuStatusEnum.RECYCLE)));

        assertEquals(List.of(1L), controller.getSpuList(ids).getData().stream()
                .map(AppProductSpuRespVO::getId).toList());
    }

    private static ProductSpuDO product(Long id, ProductSpuStatusEnum status) {
        ProductSpuDO spu = new ProductSpuDO();
        spu.setId(id);
        spu.setName("Fixture product");
        spu.setSalesCount(0);
        spu.setVirtualSalesCount(0);
        spu.setStatus(status.getStatus());
        return spu;
    }
}
