package cn.iocoder.yudao.module.product.api.property;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.module.product.api.property.dto.ProductPropertyValueDetailRespDTO;
import cn.iocoder.yudao.module.product.dal.dataobject.property.ProductPropertyDO;
import cn.iocoder.yudao.module.product.dal.dataobject.property.ProductPropertyValueDO;
import cn.iocoder.yudao.module.product.service.property.ProductPropertyService;
import cn.iocoder.yudao.module.product.service.property.ProductPropertyValueService;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertMap;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;

@Service
public class ProductPropertyApiImpl implements ProductPropertyApi {

    @Resource
    private ProductPropertyService productPropertyService;
    @Resource
    private ProductPropertyValueService productPropertyValueService;

    @Override
    public Map<Long, ProductPropertyValueDetailRespDTO> getPropertyValueMap(Collection<Long> valueIds) {
        if (CollUtil.isEmpty(valueIds)) {
            return Collections.emptyMap();
        }
        List<ProductPropertyValueDO> values = productPropertyValueService.getPropertyValueList(valueIds);
        if (CollUtil.isEmpty(values)) {
            return Collections.emptyMap();
        }
        Map<Long, ProductPropertyDO> properties = convertMap(
                productPropertyService.getPropertyList(convertSet(values, ProductPropertyValueDO::getPropertyId)),
                ProductPropertyDO::getId);
        return convertMap(values, ProductPropertyValueDO::getId, value -> {
            ProductPropertyValueDetailRespDTO dto = new ProductPropertyValueDetailRespDTO()
                    .setPropertyId(value.getPropertyId()).setValueId(value.getId())
                    .setValueName(value.getName()).setValueTranslations(value.getTranslations());
            ProductPropertyDO property = properties.get(value.getPropertyId());
            if (property != null) {
                dto.setPropertyName(property.getName()).setPropertyTranslations(property.getTranslations());
            }
            return dto;
        });
    }

}
