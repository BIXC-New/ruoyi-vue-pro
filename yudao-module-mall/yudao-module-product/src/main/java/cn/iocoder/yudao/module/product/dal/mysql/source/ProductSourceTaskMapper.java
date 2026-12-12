package cn.iocoder.yudao.module.product.dal.mysql.source;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.product.controller.admin.source.vo.ProductSourceTaskPageReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;

import static cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO.Status.*;

@Mapper
public interface ProductSourceTaskMapper extends BaseMapperX<ProductSourceTaskDO> {

    default PageResult<ProductSourceTaskDO> selectTasks(ProductSourceTaskPageReqVO req) {
        LambdaQueryWrapperX<ProductSourceTaskDO> query = new LambdaQueryWrapperX<>();
        query.select(ProductSourceTaskDO.class, field -> !"snapshot".equals(field.getProperty()));
        query.eq(ProductSourceTaskDO::getPlatformId, req.getPlatformId())
                .eqIfPresent(ProductSourceTaskDO::getStatus, req.getStatus())
                .eqIfPresent(ProductSourceTaskDO::getBatchNo, req.getBatchNo())
                .orderByDesc(ProductSourceTaskDO::getId);
        return selectPage(req, query);
    }

    // 在行级条件更新后才允许发出请求，调用外部平台期间不持有数据库事务。
    default boolean claim(ProductSourceTaskDO task, LocalDateTime now) {
        return update(null, Wrappers.<ProductSourceTaskDO>lambdaUpdate()
                .eq(ProductSourceTaskDO::getId, task.getId())
                .eq(ProductSourceTaskDO::getStatus, task.getStatus())
                .eq(ProductSourceTaskDO::getAttempts, task.getAttempts())
                .set(ProductSourceTaskDO::getStatus, RUNNING)
                .set(ProductSourceTaskDO::getStartedAt, now)
                .set(ProductSourceTaskDO::getFailure, null)
                .set(ProductSourceTaskDO::getAttempts, task.getAttempts() + 1)) == 1;
    }

    default boolean finish(ProductSourceTaskDO task, String snapshot, String name, Integer skuCount, String failure) {
        return update(null, Wrappers.<ProductSourceTaskDO>lambdaUpdate()
                .eq(ProductSourceTaskDO::getId, task.getId())
                .eq(ProductSourceTaskDO::getStatus, RUNNING)
                .eq(ProductSourceTaskDO::getAttempts, task.getAttempts() + 1)
                .set(ProductSourceTaskDO::getStatus, failure == null ? READY : FAILED)
                .set(ProductSourceTaskDO::getProductName, name)
                .set(ProductSourceTaskDO::getSkuCount, skuCount)
                .set(ProductSourceTaskDO::getSnapshot, snapshot)
                .set(ProductSourceTaskDO::getFailure, failure)) == 1;
    }
}
