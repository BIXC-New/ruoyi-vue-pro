package cn.iocoder.yudao.module.trade.service.exception;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.module.pay.api.order.PayOrderApi;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderLogDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderLogMapper;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderOperateTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_PAYMENT_REVIEW_REQUIRED;

/** 独立代理保证事务传播生效。不查、不锁支付表；只记录发起意图，不推断资金结果。 */
@Service
public class TradePaymentAttemptService {
    @Resource
    private TradeOrderLogMapper logs;
    @Resource
    private PayOrderApi payOrders;

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void audit(Long orderId, TradeOrderOperateTypeEnum operation) {
        int closed = TradeOrderStatusEnum.CANCELED.getStatus();
        if (logs.insert(TradeOrderLogDO.builder().userId(getLoginUserId()).userType(UserTypeEnum.ADMIN.getValue())
                .orderId(orderId).beforeStatus(closed).afterStatus(closed)
                .operateType(operation.getType()).content(operation.getContent()).build()) != 1) {
            throw exception(ORDER_PAYMENT_REVIEW_REQUIRED);
        }
    }

    // 和原异步关单一样不让 PayOrderApi.closeOrder 加入交易侧事务，避免渠道变更被业务异常回滚。
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void close(Long paymentId) {
        payOrders.closeOrder(paymentId);
    }
}
