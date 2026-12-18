package cn.iocoder.yudao.module.trade.service.exception;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeMoneyMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.service.exception.ClosedPaymentPolicy.Action;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.*;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.getRequiredTenantId;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_PAYMENT_REVIEW_REQUIRED;
import static cn.iocoder.yudao.module.trade.enums.order.TradeOrderOperateTypeEnum.*;

@Service
public class TradeMoneyService {
    @Resource
    private TradeMoneyMapper mapper;
    @Resource
    private TradePaymentAttemptService attempts;
    @Resource
    private TradeOrderMapper orders;
    @Resource
    private TradeOrderProperties properties;
    @Resource
    private PayRefundApi payRefunds;

    public Map<Long, RefundTrace> refundTraces(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        // 仅供经鉴权的售后单使用。跨单/重复记录只能核对，不能据此展示渠道错误或重试。
        return mapper.selectRefundTraces(getRequiredTenantId(), properties.getPayAppKey(), ids).stream()
                .collect(Collectors.toMap(RefundTrace::getSaleId, Function.identity(),
                        (a, b) -> new RefundTrace().setSaleId(a.getSaleId()).setState("REVIEW")));
    }

    public void validateRefundSubmission(Long id) {
        RefundTrace trace = refundTraces(List.of(id)).get(id);
        if (trace == null || !("NOT_SENT".equals(trace.getState()) || "FAILURE".equals(trace.getState()))) {
            throw exception(ORDER_PAYMENT_REVIEW_REQUIRED);
        }
    }

    public void recoverSuccessfulRefund(Long id) {
        RefundTrace trace = refundTraces(List.of(id)).get(id);
        if (trace != null && "SUCCESS".equals(trace.getState()) && trace.getRefundId() != null) {
            mapper.bindMissingRefund(getRequiredTenantId(), id, trace.getRefundId());
        }
    }

    public void fillClosedPaymentActions(List<Row> rows) {
        List<Long> ids = rows.stream().filter(r -> r.getType() == Type.CLOSE_PENDING
                        || (r.getType() == Type.PAID_UNSYNCED && TradeOrderStatusEnum.isCanceled(r.getOrderStatus())))
                .map(Row::getOrderId).toList();
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, ClosedPayment> payments = new HashMap<>();
        for (ClosedPayment item : mapper.selectClosedPayments(getRequiredTenantId(), properties.getPayAppKey(), ids)) {
            payments.merge(item.getOrderId(), item, (a, b) -> new ClosedPayment());
        }
        for (Row row : rows) {
            ClosedPayment payment = payments.get(row.getOrderId());
            if (payment == null || !(row.getType() == Type.CLOSE_PENDING || row.getType() == Type.PAID_UNSYNCED)) {
                continue;
            }
            row.setPaymentAction(payment.action()).setOwnerId(payment.getOwnerId())
                    .setMine(payment.getOwnerId() != null && payment.getOwnerId().equals(getLoginUserId()));
        }
    }

    // 同一交易单串行认领。接手要求明确提交当前处理人，避免覆盖另一位管理员的并发操作。
    @Transactional(rollbackFor = Exception.class)
    public void claim(PaymentRequest request) {
        if (orders.selectByIdForUpdate(request.id()) == null) {
            throw exception(ORDER_PAYMENT_REVIEW_REQUIRED);
        }
        ClosedPayment payment = current(request);
        if (Objects.equals(payment.getOwnerId(), getLoginUserId())) {
            return;
        }
        if (!Objects.equals(payment.getOwnerId(), request.previousOwnerId()) || payment.action() == Action.RESOLVED) {
            throw exception(ORDER_PAYMENT_REVIEW_REQUIRED);
        }
        attempts.audit(payment.getOrderId(), ADMIN_CLAIM_PAYMENT);
    }

    // 交易单已取消，资金处置不调用交易侧支付回调，绝不复活、发货或二次解锁库存。
    @Transactional(rollbackFor = Exception.class)
    public void retryClose(PaymentRequest request) {
        ClosedPayment payment = owned(request, Action.RETRY_CLOSE);
        attempts.audit(payment.getOrderId(), ADMIN_RETRY_CLOSE);
        attempts.close(payment.getPaymentId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void refund(PaymentRequest request, String ip) {
        ClosedPayment payment = owned(request, Action.REFUND);
        attempts.audit(payment.getOrderId(), ADMIN_REFUND_CLOSED);
        // 复用原整单退款号。Pay 层按支付单加锁，同号、同金额且明确失败才允许新尝试。
        payRefunds.createRefund(new PayRefundCreateReqDTO().setAppKey(properties.getPayAppKey())
                .setPayOrderId(payment.getPaymentId())
                .setUserId(payment.getUserId()).setUserType(UserTypeEnum.MEMBER.getValue()).setUserIp(ip)
                .setMerchantOrderId(payment.getOrderId().toString()).setMerchantRefundId("order-" + payment.getOrderId())
                .setPrice(payment.getPaid()).setReason("订单取消后收款，人工核对后原路退款"));
    }

    private ClosedPayment current(PaymentRequest request) {
        List<ClosedPayment> matches = mapper.selectClosedPayments(getRequiredTenantId(), properties.getPayAppKey(),
                List.of(request.id()));
        if (matches.size() != 1 || getLoginUserId() == null) {
            throw exception(ORDER_PAYMENT_REVIEW_REQUIRED);
        }
        ClosedPayment payment = matches.get(0);
        if (!request.paymentId().equals(payment.getPaymentId()) || !request.amountFen().equals(payment.getPaid())) {
            throw exception(ORDER_PAYMENT_REVIEW_REQUIRED);
        }
        return payment;
    }

    private ClosedPayment owned(PaymentRequest request, Action expected) {
        // 只锁交易单。并发认领/退款必须等前一笔操作提交，支付模块独立提交，回调不复活交易单。
        if (orders.selectByIdForUpdate(request.id()) == null) {
            throw exception(ORDER_PAYMENT_REVIEW_REQUIRED);
        }
        ClosedPayment payment = current(request);
        if (!getLoginUserId().equals(payment.getOwnerId()) || payment.action() != expected) {
            throw exception(ORDER_PAYMENT_REVIEW_REQUIRED);
        }
        return payment;
    }
}
