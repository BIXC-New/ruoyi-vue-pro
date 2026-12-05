package cn.iocoder.yudao.module.statistics.service.trade;

import cn.iocoder.yudao.module.statistics.service.trade.bo.AfterSaleSummaryRespBO;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 售后统计 Service 接口
 *
 * @author owen
 */
public interface AfterSaleStatisticsService {

    /**
     * 获取售后单统计
     *
     * @param beginTime 起始时间
     * @param endTime   截止时间
     * @return 售后统计结果
     */
    AfterSaleSummaryRespBO getAfterSaleSummary(LocalDateTime beginTime, LocalDateTime endTime);

    /**
     * 一次查询多个状态的售后单数量。没有数据的状态不出现在结果中。
     */
    Map<Integer, Long> getCountMapByStatuses(List<AfterSaleStatusEnum> statuses);

}
