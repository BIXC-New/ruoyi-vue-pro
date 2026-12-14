package cn.iocoder.yudao.module.product.service.spu;

import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourcePlatformDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SourceDuplicateScopeTest {
    @Test
    void offerIsSharedAcross1688AccountsButGenericSourcesAreIndependent() {
        var accounts = List.of(new ProductSourcePlatformDO().setId(1L).setPlatformCode("1688"),
                new ProductSourcePlatformDO().setId(2L).setPlatformCode("1688"),
                new ProductSourcePlatformDO().setId(3L).setPlatformCode("generic"),
                new ProductSourcePlatformDO().setId(4L).setPlatformCode("generic"));
        var spu = new ProductSpuDO().setSourceProductId("42").setSourcePlatformCode("1688").setSourcePlatformId(2L);
        assertEquals(List.of(1L, 2L), ProductSpuServiceImpl.duplicateScope(spu, accounts));
        spu.setSourcePlatformCode("generic").setSourcePlatformId(4L);
        assertEquals(List.of(4L), ProductSpuServiceImpl.duplicateScope(spu, accounts));
    }
}
