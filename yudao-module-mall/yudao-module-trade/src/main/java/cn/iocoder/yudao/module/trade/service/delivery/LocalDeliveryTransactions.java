package cn.iocoder.yudao.module.trade.service.delivery;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryAutoLogMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderRefundStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Dispatch;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Event;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Progress;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Status;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import cn.iocoder.yudao.module.trade.service.order.handler.TradeOrderHandler;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum.*;

@Service
public class LocalDeliveryTransactions {

    private final TradeOrderMapper orderMapper;
    private final TradeOrderItemMapper itemMapper;
    private final DeliveryAutoLogMapper logMapper;
    private final List<TradeOrderHandler> orderHandlers;
    private final TradeOrderUpdateService orderUpdateService;

    public LocalDeliveryTransactions(TradeOrderMapper orderMapper, TradeOrderItemMapper itemMapper,
                                     DeliveryAutoLogMapper logMapper, List<TradeOrderHandler> orderHandlers,
                                     @Lazy TradeOrderUpdateService orderUpdateService) {
        this.orderMapper = orderMapper;
        this.itemMapper = itemMapper;
        this.logMapper = logMapper;
        this.orderHandlers = orderHandlers;
        this.orderUpdateService = orderUpdateService;
    }

    /**
     * 订单行锁保证支付通知、自动补偿和后台补发只占用一次下单机会。
     */
    @Transactional(rollbackFor = Exception.class)
    public Reserved reserve(Long orderId, boolean manual, LocalDateTime lease) {
        TradeOrderDO order = orderMapper.selectByIdForUpdate(orderId);
        if (order == null || !DeliveryTypeEnum.isLocal(order.getDeliveryType())
                || !Boolean.TRUE.equals(order.getPayStatus())
                || !TradeOrderStatusEnum.isUndelivered(order.getStatus())
                || !TradeOrderRefundStatusEnum.NONE.getStatus().equals(order.getRefundStatus())
                || !DeliveryAutoTransactions.isEligible(itemMapper.selectListByOrderId(order.getId()))) {
            return null;
        }
        DeliveryAutoLogDO previous = logMapper.selectLatest(orderId, true);
        if (previous != null && !(manual && (FAILED.name().equals(previous.getStatus())
                || CANCELLED.name().equals(previous.getStatus())))) {
            return null;
        }
        orderHandlers.forEach(handler -> handler.beforeDeliveryOrder(order));
        Dispatch dispatch = JsonUtils.parseObject(order.getLocalDeliveryDispatch(), Dispatch.class);
        if (dispatch == null) {
            return null;
        }

        LocalDateTime now = LocalDateTime.now();
        String requestNo = IdUtil.fastSimpleUUID();
        Event event = new Event(manual ? "RETRY" : "SUBMIT", "WAITING_SUBMISSION", now, "开始向同城配送服务商下单");
        DeliveryAutoLogDO entry = new DeliveryAutoLogDO()
                .setOrderId(orderId).setOrderNo(order.getNo()).setDeliveryType(DeliveryTypeEnum.LOCAL.getType())
                .setProvider(dispatch.provider()).setRequestNo(requestNo).setStatus(PROCESSING.name())
                .setCallbackSalt(IdUtil.fastSimpleUUID() + IdUtil.fastSimpleUUID()).setNotifyUserId(0L)
                .setQuotedPrice(BigDecimal.valueOf(dispatch.quote().fee(), 2))
                .setNextSyncTime(now).setLocalSyncLeaseUntil(lease)
                .setLocalDeliveryHistory(JsonUtils.toJsonString(List.of(event)));
        logMapper.insert(entry);
        return new Reserved(entry, dispatch);
    }

    /**
     * 在同一事务内更新配送记录和商城发货状态。远程调用在事务外执行。
     */
    @Transactional(rollbackFor = Exception.class)
    public void apply(Long id, Long orderId, LocalDateTime lease, String operation, DeliveryAutoStatusEnum status,
                      Progress progress, String code, String message) {
        TradeOrderDO order = orderMapper.selectByIdForUpdate(orderId);
        DeliveryAutoLogDO entry = logMapper.selectByIdForUpdate(id);
        if (entry == null || !Objects.equals(entry.getLocalSyncLeaseUntil(), lease)) {
            return;
        }
        Progress previous = JsonUtils.parseObject(entry.getLocalDeliveryProgress(), Progress.class);
        if (progress != null && (StrUtil.isBlank(progress.platformOrderId()) || progress.platformOrderId().length() > 64
                || progress.status() == null
                || (previous != null && !Objects.equals(previous.platformOrderId(), progress.platformOrderId())))) {
            status = CONFLICT;
            progress = null;
            code = "INVALID_PROGRESS";
            message = "服务商配送单信息异常，请核对";
        }
        if (progress != null && previous != null && isStale(previous, progress)) {
            status = ACCEPTED;
            progress = null;
            code = "STALE_PROGRESS";
            message = "已忽略早于当前进度的状态";
        }
        String eventStatus = progress == null ? (previous == null ? null : previous.status().name())
                : progress.status().name();
        if (status == FAILED || status == UNKNOWN || status == CONFLICT) {
            eventStatus = "EXCEPTION";
        } else if (status == CANCELLED) {
            eventStatus = "CANCELLED";
        }

        // 相同的定时查单结果只刷新下次同步时间，保留真实的状态变化和人工操作。
        LocalDateTime now = LocalDateTime.now();
        DeliveryAutoLogDO update = new DeliveryAutoLogDO().setId(id).setStatus(status.name())
                .setResponseCode(code).setResponseMessage(message).setNextSyncTime(now.plusMinutes(1));
        boolean backgroundSync = "POLL".equals(operation) || "CALLBACK".equals(operation);
        if (!backgroundSync || !Objects.equals(entry.getStatus(), status.name())
                || !Objects.equals(entry.getPlatformStatus(), eventStatus)
                || !Objects.equals(entry.getResponseCode(), code)) {
            List<Event> history = new ArrayList<>(JsonUtils.parseArray(entry.getLocalDeliveryHistory(), Event.class));
            LocalDateTime eventTime = progress == null || progress.occurredAt() == null ? now : progress.occurredAt();
            history.add(new Event(operation, eventStatus, eventTime, message));
            if (history.size() > 100) {
                history.remove(1); // 保留本次下单记录和最近的配送操作
            }
            update.setLocalDeliveryHistory(JsonUtils.toJsonString(history));
        }
        if (progress != null) {
            update.setPlatformOrderId(progress.platformOrderId())
                    .setLocalDeliveryProgress(JsonUtils.toJsonString(progress));
        }
        update.setPlatformStatus(eventStatus);
        logMapper.completeLocalSync(update, lease);

        boolean hasLeftStore = progress != null
                && (status == SHIPPED || (status == ACCEPTED && progress.status() == Status.DELIVERING));
        if (hasLeftStore && !isCancellationRequired(order) && TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            orderUpdateService.deliveryLocalOrder(orderId, progress.platformOrderId());
        }
    }

    static boolean isCancellationRequired(TradeOrderDO order) {
        return order == null || TradeOrderStatusEnum.isCanceled(order.getStatus())
                || TradeOrderRefundStatusEnum.ALL.getStatus().equals(order.getRefundStatus());
    }

    private static boolean isStale(Progress previous, Progress current) {
        if (previous.occurredAt() != null && current.occurredAt() != null
                && current.occurredAt().isBefore(previous.occurredAt())) {
            return true;
        }
        return previous.status().ordinal() <= Status.DELIVERED.ordinal()
                && current.status().ordinal() < previous.status().ordinal();
    }

    public record Reserved(DeliveryAutoLogDO log, Dispatch dispatch) {
    }

}
