package cn.iocoder.yudao.module.trade.dal.mysql.aftersale;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSalePageReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSalePageReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.Collection;

import static cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum.APPLY;
import static cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum.BUYER_DELIVERY;
import static cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum.MERCHANT_PENDING_STATUSES;
import static cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum.WAIT_REFUND;

@Mapper
public interface AfterSaleMapper extends BaseMapperX<AfterSaleDO> {

    default AfterSaleDO selectByIdForUpdate(Long id) {
        return selectOne(new LambdaQueryWrapperX<AfterSaleDO>()
                .eq(AfterSaleDO::getId, id).last("FOR UPDATE"));
    }

    default PageResult<AfterSaleDO> selectPage(AfterSalePageReqVO reqVO) {
        LambdaQueryWrapperX<AfterSaleDO> query = new LambdaQueryWrapperX<AfterSaleDO>()
                .eqIfPresent(AfterSaleDO::getUserId, reqVO.getUserId())
                .likeIfPresent(AfterSaleDO::getNo, reqVO.getNo())
                .eqIfPresent(AfterSaleDO::getStatus, reqVO.getStatus())
                .eqIfPresent(AfterSaleDO::getType, reqVO.getType())
                .eqIfPresent(AfterSaleDO::getWay, reqVO.getWay())
                .likeIfPresent(AfterSaleDO::getOrderNo, reqVO.getOrderNo())
                .likeIfPresent(AfterSaleDO::getSpuName, reqVO.getSpuName())
                .betweenIfPresent(AfterSaleDO::getCreateTime, reqVO.getCreateTime())
                .orderByDesc(AfterSaleDO::getId);
        if (reqVO.getPendingHours() != null) {
            LocalDateTime cutoff = LocalDateTime.now().minusHours(reqVO.getPendingHours());
            // 按当前环节起算，避免把等待买家退货的时间算入商家处理时长。
            query.and(pending -> pending
                    .nested(audit -> audit.eq(AfterSaleDO::getStatus, APPLY.getStatus())
                            .le(AfterSaleDO::getCreateTime, cutoff))
                    .or(receive -> receive.eq(AfterSaleDO::getStatus, BUYER_DELIVERY.getStatus())
                            .le(AfterSaleDO::getDeliveryTime, cutoff))
                    .or(refund -> refund.eq(AfterSaleDO::getStatus, WAIT_REFUND.getStatus())
                            .and(start -> start.le(AfterSaleDO::getReceiveTime, cutoff)
                                    .or(audit -> audit.isNull(AfterSaleDO::getReceiveTime)
                                            .le(AfterSaleDO::getAuditTime, cutoff)))));
        } else if (Boolean.TRUE.equals(reqVO.getPendingOnly())) {
            query.in(AfterSaleDO::getStatus,
                    MERCHANT_PENDING_STATUSES.stream().map(AfterSaleStatusEnum::getStatus).toList());
        }
        return selectPage(reqVO, query);
    }

    default PageResult<AfterSaleDO> selectPage(Long userId, AppAfterSalePageReqVO pageReqVO) {
        return selectPage(pageReqVO, new LambdaQueryWrapperX<AfterSaleDO>()
                .eq(AfterSaleDO::getUserId, userId)
                .inIfPresent(AfterSaleDO::getStatus, pageReqVO.getStatuses())
                .orderByDesc(AfterSaleDO::getId));
    }

    default int updateByIdAndStatus(Long id, Integer status, AfterSaleDO update) {
        return update(update, new LambdaUpdateWrapper<AfterSaleDO>()
                .eq(AfterSaleDO::getId, id).eq(AfterSaleDO::getStatus, status));
    }

    default AfterSaleDO selectByIdAndUserId(Long id, Long userId) {
        return selectOne(AfterSaleDO::getId, id,
                AfterSaleDO::getUserId, userId);
    }

    default Long selectCountByUserIdAndStatus(Long userId, Collection<Integer> statuses) {
        return selectCount(new LambdaQueryWrapperX<AfterSaleDO>()
                .eq(AfterSaleDO::getUserId, userId)
                .in(AfterSaleDO::getStatus, statuses));
    }

}
