package cn.iocoder.yudao.module.product.api.property;

import cn.iocoder.yudao.module.product.api.property.dto.ProductPropertyValueDetailRespDTO;

import java.util.Collection;
import java.util.Map;

public interface ProductPropertyApi {

    /**
     * 根据属性值编号批量获得属性、属性值和译文。
     */
    Map<Long, ProductPropertyValueDetailRespDTO> getPropertyValueMap(Collection<Long> valueIds);

}
