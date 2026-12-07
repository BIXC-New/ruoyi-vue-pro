package cn.iocoder.yudao.module.trade.controller.app.base;

import cn.iocoder.yudao.module.product.api.property.ProductPropertyApi;
import cn.iocoder.yudao.module.product.api.property.dto.ProductPropertyValueDetailRespDTO;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.trade.controller.app.base.property.AppProductPropertyValueDetailRespVO;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;

/**
 * 本地化 App 交易响应。交易持久化数据继续使用下单时的中文快照。
 */
@Component
public class TradeAppProductLocalizer {

    @Resource
    private ProductSpuApi productSpuApi;
    @Resource
    private ProductPropertyApi productPropertyApi;

    public <T> void localize(List<T> items, Function<T, Long> getSpuId, Function<T, String> getSpuName,
                             BiConsumer<T, String> setSpuName,
                             Function<T, List<AppProductPropertyValueDetailRespVO>> getProperties) {
        if (MallLanguage.CHINESE.equals(MallLanguage.current()) || items == null || items.isEmpty()) {
            return;
        }
        Set<Long> spuIds = convertSet(items, getSpuId);
        Map<Long, ProductSpuRespDTO> spus = productSpuApi.getSpuMap(spuIds);

        List<AppProductPropertyValueDetailRespVO> properties = new ArrayList<>();
        for (T item : items) {
            Long spuId = getSpuId.apply(item);
            if (spuId != null) {
                ProductSpuRespDTO spu = spus.get(spuId);
                setSpuName.accept(item, MallLanguage.productName(spu == null ? null : spu.getTranslations(), getSpuName.apply(item), spuId));
            }
            List<AppProductPropertyValueDetailRespVO> itemProperties = getProperties.apply(item);
            if (itemProperties != null) {
                properties.addAll(itemProperties);
            }
        }
        Set<Long> valueIds = convertSet(properties, AppProductPropertyValueDetailRespVO::getValueId);
        Map<Long, ProductPropertyValueDetailRespDTO> values = productPropertyApi.getPropertyValueMap(valueIds);
        for (AppProductPropertyValueDetailRespVO property : properties) {
            ProductPropertyValueDetailRespDTO value = values.get(property.getValueId());
            property.setPropertyName(MallLanguage.propertyName(value == null ? null : value.getPropertyTranslations(),
                    property.getPropertyName(), property.getPropertyId()));
            property.setValueName(MallLanguage.valueName(value == null ? null : value.getValueTranslations(),
                    property.getValueName(), property.getValueId()));
        }
    }

}
