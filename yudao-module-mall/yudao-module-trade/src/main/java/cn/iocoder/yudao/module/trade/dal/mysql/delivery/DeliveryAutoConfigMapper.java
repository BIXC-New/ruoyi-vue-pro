package cn.iocoder.yudao.module.trade.dal.mysql.delivery;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoConfigDO;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;

@Mapper
public interface DeliveryAutoConfigMapper extends BaseMapperX<DeliveryAutoConfigDO> {

    default PageResult<DeliveryAutoConfigDO> selectPage(PageParam page) {
        return selectPage(page, new LambdaQueryWrapperX<DeliveryAutoConfigDO>()
                .orderByAsc(DeliveryAutoConfigDO::getPriority, DeliveryAutoConfigDO::getId));
    }

    default DeliveryAutoConfigDO selectPreferred(Collection<String> providers, boolean forUpdate) {
        if (providers.isEmpty()) {
            return null;
        }
        return selectOne(new LambdaQueryWrapperX<DeliveryAutoConfigDO>()
                .eq(DeliveryAutoConfigDO::getEnabled, true)
                .in(DeliveryAutoConfigDO::getProvider, providers)
                .orderByAsc(DeliveryAutoConfigDO::getPriority, DeliveryAutoConfigDO::getId)
                .last(forUpdate ? "LIMIT 1 FOR UPDATE" : "LIMIT 1"));
    }

    default List<DeliveryAutoConfigDO> selectByProviders(Collection<String> providers) {
        return providers.isEmpty() ? List.of() : selectList(new LambdaQueryWrapperX<DeliveryAutoConfigDO>()
                .in(DeliveryAutoConfigDO::getProvider, providers));
    }

    default DeliveryAutoConfigDO selectCurrent(String provider, boolean forUpdate) {
        LambdaQueryWrapperX<DeliveryAutoConfigDO> query = new LambdaQueryWrapperX<DeliveryAutoConfigDO>()
                .eq(DeliveryAutoConfigDO::getProvider, provider);
        if (forUpdate) {
            query.last("FOR UPDATE");
        }
        return selectOne(query);
    }

}
