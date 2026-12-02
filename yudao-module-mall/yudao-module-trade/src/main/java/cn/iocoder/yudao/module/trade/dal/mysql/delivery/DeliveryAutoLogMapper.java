package cn.iocoder.yudao.module.trade.dal.mysql.delivery;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto.DeliveryAutoLogPageReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoLogDO;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface DeliveryAutoLogMapper extends BaseMapperX<DeliveryAutoLogDO> {

    default DeliveryAutoLogDO selectLatest(Long orderId, boolean forUpdate) {
        return selectOne(new LambdaQueryWrapperX<DeliveryAutoLogDO>()
                .eq(DeliveryAutoLogDO::getOrderId, orderId)
                .orderByDesc(DeliveryAutoLogDO::getId).last(forUpdate ? "LIMIT 1 FOR UPDATE" : "LIMIT 1"));
    }

    default PageResult<DeliveryAutoLogDO> selectPage(DeliveryAutoLogPageReqVO reqVO) {
        return selectPage(reqVO, new LambdaQueryWrapperX<DeliveryAutoLogDO>()
                .eqIfPresent(DeliveryAutoLogDO::getOrderId, reqVO.getOrderId())
                .eqIfPresent(DeliveryAutoLogDO::getOrderNo, reqVO.getOrderNo())
                .eqIfPresent(DeliveryAutoLogDO::getProvider, reqVO.getProvider())
                .eqIfPresent(DeliveryAutoLogDO::getStatus, reqVO.getStatus() == null ? null : reqVO.getStatus().name())
                .orderByDesc(DeliveryAutoLogDO::getId));
    }

    default List<DeliveryAutoLogDO> selectDue(LocalDateTime now) {
        return selectList(new LambdaQueryWrapperX<DeliveryAutoLogDO>()
                .in(DeliveryAutoLogDO::getStatus, List.of("PROCESSING", "ACCEPTED", "UNKNOWN"))
                .le(DeliveryAutoLogDO::getNextSyncTime, now)
                .orderByAsc(DeliveryAutoLogDO::getNextSyncTime).last("LIMIT 20"));
    }

    default boolean leaseSync(DeliveryAutoLogDO log, LocalDateTime expires) {
        return update(new LambdaUpdateWrapper<DeliveryAutoLogDO>()
                .eq(DeliveryAutoLogDO::getId, log.getId())
                .eq(DeliveryAutoLogDO::getStatus, log.getStatus())
                .eq(DeliveryAutoLogDO::getNextSyncTime, log.getNextSyncTime())
                .set(DeliveryAutoLogDO::getNextSyncTime, expires)) == 1;
    }

    default void acceptCallbackTask(Long id, String taskId, String platformOrderId, LocalDateTime now) {
        update(new LambdaUpdateWrapper<DeliveryAutoLogDO>()
                .eq(DeliveryAutoLogDO::getId, id)
                .in(DeliveryAutoLogDO::getStatus, List.of(DeliveryAutoStatusEnum.UNKNOWN.name(),
                        DeliveryAutoStatusEnum.PROCESSING.name()))
                .isNull(DeliveryAutoLogDO::getPlatformTaskId)
                .set(DeliveryAutoLogDO::getPlatformOrderId, platformOrderId)
                .set(DeliveryAutoLogDO::getPlatformTaskId, taskId)
                .setSql("next_sync_time = CASE WHEN status = 'UNKNOWN' THEN {0} ELSE next_sync_time END", now));
    }

    default boolean hasActiveShipment(String provider) {
        return exists(new LambdaQueryWrapperX<DeliveryAutoLogDO>()
                .eq(DeliveryAutoLogDO::getProvider, provider)
                .in(DeliveryAutoLogDO::getStatus, List.of("PROCESSING", "ACCEPTED", "UNKNOWN", "CONFLICT")));
    }

    default DeliveryAutoLogDO selectByIdForUpdate(Long id) {
        return selectOne(new LambdaQueryWrapperX<DeliveryAutoLogDO>()
                .eq(DeliveryAutoLogDO::getId, id).last("FOR UPDATE"));
    }

    default List<Long> selectPendingNotificationIds() {
        return selectList(new LambdaQueryWrapperX<DeliveryAutoLogDO>()
                .select(DeliveryAutoLogDO::getId).eq(DeliveryAutoLogDO::getNotificationStatus, "PENDING")
                .orderByAsc(DeliveryAutoLogDO::getId).last("LIMIT 20")).stream().map(DeliveryAutoLogDO::getId).toList();
    }

    default boolean completeProcessing(DeliveryAutoLogDO update, LocalDateTime expectedSyncTime) {
        return update(update, new LambdaUpdateWrapper<DeliveryAutoLogDO>()
                .eq(DeliveryAutoLogDO::getId, update.getId())
                .eq(DeliveryAutoLogDO::getNextSyncTime, expectedSyncTime)
                .eq(DeliveryAutoLogDO::getStatus, DeliveryAutoStatusEnum.PROCESSING.name())) == 1;
    }

}
