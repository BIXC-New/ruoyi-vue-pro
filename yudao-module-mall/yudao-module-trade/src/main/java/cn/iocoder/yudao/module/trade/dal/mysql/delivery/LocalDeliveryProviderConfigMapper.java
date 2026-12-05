package cn.iocoder.yudao.module.trade.dal.mysql.delivery;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.LocalDeliveryProviderConfigDO;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface LocalDeliveryProviderConfigMapper extends BaseMapperX<LocalDeliveryProviderConfigDO> {

    default PageResult<LocalDeliveryProviderConfigDO> selectPage(PageParam pageParam) {
        return selectPage(pageParam, new LambdaQueryWrapperX<LocalDeliveryProviderConfigDO>()
                .orderByDesc(LocalDeliveryProviderConfigDO::getId));
    }

    default List<LocalDeliveryProviderConfigDO> selectOptions() {
        return selectList(new LambdaQueryWrapperX<LocalDeliveryProviderConfigDO>()
                .select(LocalDeliveryProviderConfigDO::getProvider, LocalDeliveryProviderConfigDO::getName,
                        LocalDeliveryProviderConfigDO::getEnabled)
                .orderByAsc(LocalDeliveryProviderConfigDO::getProvider));
    }

    default boolean existsDisabled(String provider) {
        return exists(new LambdaQueryWrapperX<LocalDeliveryProviderConfigDO>()
                .eq(LocalDeliveryProviderConfigDO::getProvider, provider)
                .eq(LocalDeliveryProviderConfigDO::getEnabled, false));
    }

}
