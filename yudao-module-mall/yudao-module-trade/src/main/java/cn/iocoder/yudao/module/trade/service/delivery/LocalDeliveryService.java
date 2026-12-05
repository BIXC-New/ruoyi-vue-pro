package cn.iocoder.yudao.module.trade.service.delivery;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryAutoLogMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Dispatch;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Event;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Progress;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Status;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryTransactions.Reserved;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;
import static cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class LocalDeliveryService {

    private final TradeOrderMapper orderMapper;
    private final DeliveryAutoLogMapper logMapper;
    private final LocalDeliveryCheckoutService checkoutService;
    private final LocalDeliveryTransactions transactions;

    /**
     * 支付事务提交后立即派单。定时任务扫描未占用的订单，恢复提交后中断的派单。
     */
    @Async
    @TransactionalEventListener
    public void onFulfillmentChanged(FulfillmentChanged event) {
        TenantUtils.execute(event.tenantId(), () -> event.orderIds().forEach(orderId -> safely(orderId, () -> {
            if (event.cancelled()) {
                DeliveryAutoLogDO entry = logMapper.selectLatest(orderId, false);
                if (entry != null) {
                    synchronize(entry, "CANCEL_CHECK");
                }
            } else {
                submit(orderId, false);
            }
        })));
    }

    public void processPending() {
        long afterId = 0L;
        // 逐页越过仍在拼团或售后的订单，避免阻塞其它已经可履约的订单。
        while (true) {
            List<TradeOrderDO> candidates = orderMapper.selectAutoDeliveryCandidates(afterId, DeliveryTypeEnum.LOCAL);
            for (TradeOrderDO candidate : candidates) {
                safely(candidate.getId(), () -> submit(candidate.getId(), false));
            }
            if (candidates.size() < 50) {
                break;
            }
            afterId = candidates.get(candidates.size() - 1).getId();
        }
        for (DeliveryAutoLogDO entry : logMapper.selectDueLocal(LocalDateTime.now())) {
            safely(entry.getOrderId(), () -> synchronize(entry, "POLL"));
        }
    }

    public void submit(Long orderId, boolean manual) {
        LocalDateTime lease = newLease();
        Reserved reserved = transactions.reserve(orderId, manual, lease);
        if (reserved == null) {
            if (manual) {
                throw exception(DELIVERY_LOCAL_UNAVAILABLE, "当前订单不可派单，或已有待处理配送单");
            }
            return;
        }

        DeliveryAutoLogDO entry = reserved.log();
        LocalDeliveryClient client = checkoutService.findClient(entry.getProvider()).orElse(null);
        if (client == null) {
            apply(entry, lease, "SUBMIT", FAILED, null, "NO_PROVIDER", "服务商暂不可用");
            return;
        }
        if (LocalDeliveryTransactions.isCancellationRequired(orderMapper.selectById(orderId))) {
            apply(entry, lease, "CANCEL", CANCELLED, null, "CANCELLED_BEFORE_SUBMIT", "商城订单已取消，无需派单");
            return;
        }

        Progress progress;
        try {
            progress = client.create(entry.getRequestNo(), reserved.dispatch());
        } catch (LocalDeliveryClient.RejectedException ex) {
            apply(entry, lease, "SUBMIT", FAILED, null, "REJECTED", "服务商拒绝配送下单");
            return;
        } catch (RuntimeException ex) {
            logOperationFailure(entry, "SUBMIT", ex);
            apply(entry, lease, "SUBMIT", UNKNOWN, null, "SUBMISSION_UNCONFIRMED", "下单结果待查单确认");
            return;
        }
        applyProgress(entry, lease, "SUBMIT", progress, false);
    }

    public void refresh(DeliveryAutoLogDO entry) {
        synchronize(entry, "MANUAL_SYNC");
    }

    public boolean acknowledgeCallback(String requestNo, Map<String, String> headers, String body) {
        DeliveryAutoLogDO entry = logMapper.selectLocalByRequestNo(requestNo);
        if (entry == null) {
            return false;
        }
        LocalDeliveryClient client = checkoutService.findClient(entry.getProvider()).orElse(null);
        if (client == null || !client.verifyCallback(requestNo, headers, body)) {
            return false;
        }
        synchronize(entry, "CALLBACK");
        return true;
    }

    private void synchronize(DeliveryAutoLogDO entry, String operation) {
        LocalDateTime lease = newLease();
        if (!logMapper.claimLocalSync(entry.getId(), LocalDateTime.now(), lease)) {
            return;
        }
        // 领取租约后重读，以免用并发更新之前的服务商状态决定是否取消或补发。
        DeliveryAutoLogDO current = logMapper.selectById(entry.getId());
        LocalDeliveryClient client = checkoutService.findClient(current.getProvider()).orElse(null);
        if (client == null) {
            apply(current, lease, operation, UNKNOWN, null, "NO_PROVIDER", "服务商暂不可用，配送单待核实");
            return;
        }

        boolean cancel = LocalDeliveryTransactions.isCancellationRequired(orderMapper.selectById(current.getOrderId()));
        String action = operation;
        Optional<Progress> queried;
        try {
            queried = client.query(current.getRequestNo());
            if (cancel && queried.isPresent() && queried.get().status() != Status.CANCELLED
                    && queried.get().status() != Status.DELIVERED) {
                action = "CANCEL";
                queried = Optional.ofNullable(client.cancel(current.getRequestNo()));
                if (queried.isEmpty()) {
                    throw new IllegalStateException("取消配送未返回服务商状态");
                }
            }
        } catch (RuntimeException ex) {
            logOperationFailure(current, action, ex);
            apply(current, lease, action, UNKNOWN, null, action.equals("CANCEL") ? "CANCEL_PENDING" : "QUERY_PENDING",
                    action.equals("CANCEL") ? "配送取消结果待确认" : "服务商暂时无法查询，稍后重试");
            return;
        }
        if (queried.isEmpty()) {
            if (StrUtil.isNotBlank(current.getPlatformOrderId())) {
                apply(current, lease, action, CONFLICT, null, "ORDER_NOT_FOUND", "已受理的配送单查询不到，请核对");
            } else if (cancel) {
                apply(current, lease, action, CANCELLED, null, "NO_SHIPMENT", "已确认无需取消配送单");
            } else {
                apply(current, lease, action, FAILED, null, "NO_SHIPMENT", "查单确认服务商未创建配送单，可补发");
            }
            return;
        }
        applyProgress(current, lease, action, queried.get(), cancel);
    }

    private void applyProgress(DeliveryAutoLogDO entry, LocalDateTime lease, String operation, Progress progress,
                               boolean cancel) {
        if (progress == null || progress.status() == null || StrUtil.isBlank(progress.platformOrderId())) {
            apply(entry, lease, operation, UNKNOWN, null, "INVALID_PROGRESS", "服务商返回信息不完整，待核实");
            return;
        }
        if (cancel && progress.status() == Status.DELIVERED) {
            apply(entry, lease, operation, CONFLICT, progress, "ALREADY_DELIVERED", "商城订单已关闭，配送单已送达");
            return;
        }
        DeliveryAutoStatusEnum status = switch (progress.status()) {
            case CANCELLED -> CANCELLED;
            case DELIVERED -> SHIPPED;
            default -> ACCEPTED;
        };
        String message = switch (progress.status()) {
            case WAITING_ACCEPTANCE -> "等待骑手接单";
            case WAITING_PICKUP -> "等待骑手取货";
            case DELIVERING -> "骑手配送中";
            case DELIVERED -> "配送已送达";
            case CANCELLED -> "配送单已取消";
            case EXCEPTION -> "服务商报告配送异常";
        };
        apply(entry, lease, operation, status, progress, "OK", message);
    }

    private void apply(DeliveryAutoLogDO entry, LocalDateTime lease, String operation, DeliveryAutoStatusEnum status,
                       Progress progress, String code, String message) {
        transactions.apply(entry.getId(), entry.getOrderId(), lease, operation, status, progress, code, message);
    }

    public Map<Long, DeliveryAutoLogDO> getLatestLogs(List<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, DeliveryAutoLogDO> latestLogs = new LinkedHashMap<>();
        logMapper.selectLocalByOrderIds(orderIds).forEach(entry -> latestLogs.putIfAbsent(entry.getOrderId(), entry));
        return latestLogs;
    }

    public String getDeliveryStatus(TradeOrderDO order, DeliveryAutoLogDO entry) {
        if (entry != null) {
            return StrUtil.blankToDefault(entry.getPlatformStatus(), "WAITING_SUBMISSION");
        }
        if (TradeOrderStatusEnum.isCanceled(order.getStatus())) {
            return "CANCELLED";
        }
        return Boolean.TRUE.equals(order.getPayStatus()) ? "WAITING_SUBMISSION" : "WAITING_PAYMENT";
    }

    public DeliveryView getDeliveryView(TradeOrderDO order, DeliveryAutoLogDO entry) {
        Dispatch dispatch = JsonUtils.parseObject(order.getLocalDeliveryDispatch(), Dispatch.class);
        LocalDateTime estimatedArrival = dispatch == null ? null : dispatch.quote().estimatedArrival();
        String status = getDeliveryStatus(order, entry);
        if (entry == null) {
            return new DeliveryView(status, null, estimatedArrival, null, null, List.of());
        }
        Progress progress = JsonUtils.parseObject(entry.getLocalDeliveryProgress(), Progress.class);
        // 移动端只显示状态进度，不暴露内部调用和服务商错误详情。
        List<Event> events = JsonUtils.parseArray(entry.getLocalDeliveryHistory(), Event.class).stream()
                .filter(event -> event.status() != null)
                .map(event -> new Event(null, event.status(), event.time(), null))
                .toList();
        return new DeliveryView(status, entry.getPlatformOrderId(), estimatedArrival,
                progress == null ? null : progress.riderName(), progress == null ? null : progress.riderContact(), events);
    }

    public record DeliveryView(String status, String platformOrderId, LocalDateTime estimatedArrival,
                               String riderName, String riderContact, List<Event> events) {
    }

    public record FulfillmentChanged(List<Long> orderIds, Long tenantId, boolean cancelled) {

        public static FulfillmentChanged from(Long orderId, boolean cancelled) {
            return new FulfillmentChanged(List.of(orderId), TenantContextHolder.getTenantId(), cancelled);
        }

        public static FulfillmentChanged ready(List<Long> orderIds) {
            return new FulfillmentChanged(orderIds, TenantContextHolder.getTenantId(), false);
        }

    }

    private static LocalDateTime newLease() {
        return LocalDateTime.now().plusMinutes(3).truncatedTo(ChronoUnit.SECONDS);
    }

    private void safely(Long orderId, Runnable action) {
        try {
            action.run();
        } catch (ServiceException ex) {
            if (!ORDER_DELIVERY_FAIL_COMBINATION_RECORD_STATUS_NOT_SUCCESS.getCode().equals(ex.getCode())) {
                log.warn("[localDelivery][订单({}) 处理失败，错误码({})]", orderId, ex.getCode());
            }
        } catch (RuntimeException ex) {
            log.warn("[localDelivery][订单({}) 处理异常({})]", orderId, ex.getClass().getSimpleName());
        }
    }

    private void logOperationFailure(DeliveryAutoLogDO entry, String operation, RuntimeException ex) {
        log.warn("[localDelivery][订单({}) 服务商({}) 操作({}) 异常({})]", entry.getOrderId(),
                entry.getProvider(), operation, ex.getClass().getSimpleName());
    }

}
