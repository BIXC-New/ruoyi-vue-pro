package cn.iocoder.yudao.module.trade.service.delivery;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryAutoLogMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderRefundStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderItemAfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.DeliveryShipmentClient.Result;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderDeliveryReqVO;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import cn.iocoder.yudao.module.trade.service.order.handler.TradeOrderHandler;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.trade.service.message.TradeLifecycleEvent;
import cn.iocoder.yudao.module.trade.service.message.TradeMessageService;
import cn.iocoder.yudao.module.trade.service.message.TradeLifecycleOutbox;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_AUTO_LOG_NOT_OPERABLE;
import static cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum.*;

@Service
public class DeliveryAutoTransactions {

    private static final Set<String> PICKED_UP = Set.of("10", "12", "13", "14", "15", "101", "166", "400");
    private static final Set<String> TERMINATED = Set.of("9", "99", "610");
    private static final Set<String> PICKUP_EXCEPTION = Set.of("11", "201");

    @Resource
    private TradeOrderMapper orderMapper;
    @Resource
    private TradeOrderItemMapper itemMapper;
    @Resource
    private DeliveryAutoLogMapper logMapper;
    @Resource
    private DeliveryAutoConfigService configService;
    @Resource
    private TradeOrderUpdateService orderUpdateService;
    @Resource
    private List<TradeOrderHandler> orderHandlers;
    @Resource
    private TradeMessageService tradeMessageService;
    @Resource
    private TradeLifecycleOutbox tradeLifecycleOutbox;

    @Transactional(rollbackFor = Exception.class)
    public Reserved reserve(Long orderId, boolean manual) {
        TradeOrderDO order = orderMapper.selectByIdForUpdate(orderId);
        if (!isEligible(order)) {
            return null;
        }
        DeliveryAutoLogDO previous = logMapper.selectLatest(orderId, true);
        if (previous != null && !(manual && FAILED.name().equals(previous.getStatus()))) {
            return null;
        }
        List<TradeOrderItemDO> items = itemMapper.selectListByOrderId(orderId);
        if (!isEligible(items)) {
            return null;
        }
        orderHandlers.forEach(handler -> handler.beforeDeliveryOrder(order));
        DeliveryAutoConfigDO config = configService.getCurrentForUpdate();
        if (config == null || !Boolean.TRUE.equals(config.getEnabled())) {
            return null;
        }

        DeliveryAutoLogDO log = new DeliveryAutoLogDO().setOrderId(orderId).setOrderNo(order.getNo())
                .setProvider(config.getProvider()).setStatus(PROCESSING.name())
                .setRequestNo(IdUtil.fastSimpleUUID())
                .setCallbackSalt(IdUtil.fastSimpleUUID() + IdUtil.fastSimpleUUID())
                .setNotifyUserId(config.getNotifyUserId())
                .setNextSyncTime(LocalDateTime.now().plusMinutes(5).truncatedTo(ChronoUnit.SECONDS));
        logMapper.insert(log);
        return new Reserved(order, items, config, log);
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean prepareSubmission(DeliveryAutoLogDO selected, LocalDateTime expectedSyncTime) {
        TradeOrderDO order = orderMapper.selectByIdForUpdate(selected.getOrderId());
        if (!isEligible(order) || !isEligible(itemMapper.selectListByOrderId(order.getId()))) {
            return false;
        }
        return logMapper.completeProcessing(selected, expectedSyncTime);
    }

    /**
     * 平台结果与项目订单发货状态在同一事务内写入。调用快递平台在此事务之外。
     */
    @Transactional(rollbackFor = Exception.class)
    public void applyDetail(DeliveryAutoLogDO leased, LocalDateTime lease, Result result) {
        TradeOrderDO order = orderMapper.selectByIdForUpdate(leased.getOrderId());
        DeliveryAutoLogDO latest = logMapper.selectByIdForUpdate(leased.getId());
        if (!Objects.equals(latest.getNextSyncTime(), lease)) {
            return;
        }
        DeliveryAutoLogDO update = new DeliveryAutoLogDO().setId(latest.getId())
                .setPlatformOrderId(result.platformOrderId()).setLogisticsNo(result.logisticsNo())
                .setPlatformStatus(result.platformStatus()).setResponseCode(result.code())
                .setResponseMessage("平台已受理，等待快递员揽收").setStatus(ACCEPTED.name())
                .setNextSyncTime(LocalDateTime.now().plusMinutes(3));
        if (StrUtil.isBlank(result.platformStatus())
                || (latest.getPlatformOrderId() != null && !latest.getPlatformOrderId().equals(result.platformOrderId()))
                || (result.carrierCode() != null && !result.carrierCode().equalsIgnoreCase(latest.getExpressCode()))) {
            markFailure(update, CONFLICT, "DETAIL_MISMATCH", "平台任务信息与寄件记录不一致，请核对");
            update.setPlatformOrderId(null).setLogisticsNo(null);
        } else if (TERMINATED.contains(result.platformStatus())) {
            markFailure(update, FAILED, result.code(), "平台寄件已终止，平台状态：" + result.platformStatus());
        } else if (PICKUP_EXCEPTION.contains(result.platformStatus())) {
            markFailure(update, CONFLICT, result.code(), "平台揽收或出单异常，平台状态：" + result.platformStatus());
        } else if (!isEligible(order) || !isEligible(itemMapper.selectListByOrderId(order.getId()))) {
            String message = PICKED_UP.contains(result.platformStatus()) ? "快递已揽收，但商城订单状态已变更，请处理"
                    : "商城订单状态已变更，请在平台核对并取消尚未揽收的寄件单";
            markFailure(update, CONFLICT, "ORDER_CHANGED", message);
        } else if (PICKED_UP.contains(result.platformStatus()) && StrUtil.isNotBlank(result.logisticsNo())) {
            orderUpdateService.deliveryOrderByShipment(new TradeOrderDeliveryReqVO()
                    .setId(order.getId()).setLogisticsId(latest.getExpressId()).setLogisticsNo(result.logisticsNo()));
            update.setStatus(SHIPPED.name()).setResponseMessage("已确认平台揽收并回写商城订单");
        } else if (latest.getCreateTime().isBefore(LocalDateTime.now().minusDays(3))) {
            markFailure(update, CONFLICT, "PICKUP_TIMEOUT", "平台长时间未确认揽收，请核对寄件状态");
        }
        logMapper.updateById(update);
    }

    // Keep the shipment UNKNOWN: a delayed callback can still supply the original task.
    @Transactional(rollbackFor = Exception.class)
    public void notifyOverdueUnknown(Long id, LocalDateTime cutoff) {
        DeliveryAutoLogDO row = logMapper.selectByIdForUpdate(id);
        if (row == null || row.getNotificationStatus() != null || !UNKNOWN.name().equals(row.getStatus())
                || !DeliveryTypeEnum.EXPRESS.getType().equals(row.getDeliveryType())
                || row.getPlatformTaskId() != null || row.getCreateTime() == null || row.getCreateTime().isAfter(cutoff)
                || TenantContextHolder.getTenantId() == null) {
            return;
        }
        publishIncident(row);
    }

    @Transactional(rollbackFor = Exception.class)
    public void notifyFailure(Long logId) {
        DeliveryAutoLogDO log = logMapper.selectByIdForUpdate(logId);
        if (log == null || !"PENDING".equals(log.getNotificationStatus())) {
            return;
        }
        if (!Set.of(FAILED.name(), CONFLICT.name()).contains(log.getStatus())) {
            logMapper.updateById(new DeliveryAutoLogDO().setId(logId).setNotificationStatus("SKIPPED"));
            return;
        }
        if (TenantContextHolder.getTenantId() == null) {
            logMapper.updateById(new DeliveryAutoLogDO().setId(logId).setNotificationStatus("BLOCKED"));
            return;
        }
        publishIncident(log);
    }

    private void publishIncident(DeliveryAutoLogDO log) {
        Long logId = log.getId();
        tradeMessageService.publish(new TradeLifecycleEvent(TradeLifecycleEvent.Type.AUTO_DELIVERY_FAILED,
                TenantContextHolder.getTenantId(), log.getOrderId(), log.getOrderNo(), null, null, logId));
        // If a later conflict follows the delayed callback alert, preserve the original delivery outcome.
        tradeLifecycleOutbox.refreshIncident(TenantContextHolder.getTenantId(), logId);
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean retryBlockedNotice(Long id) {
        DeliveryAutoLogDO incident = logMapper.selectByIdForUpdate(id);
        Long tenant = TenantContextHolder.getTenantId();
        if (incident == null || tenant == null || !"BLOCKED".equals(incident.getNotificationStatus())
                || !tradeLifecycleOutbox.retryBlockedIncident(tenant, id)) {
            return false;
        }
        logMapper.updateById(new DeliveryAutoLogDO().setId(id).setNotificationStatus("QUEUED"));
        return true;
    }

    @Transactional(rollbackFor = Exception.class)
    public void releaseAfterReconciliation(Long logId) {
        DeliveryAutoLogDO previous = logMapper.selectById(logId);
        if (previous == null || orderMapper.selectByIdForUpdate(previous.getOrderId()) == null) {
            throw exception(DELIVERY_AUTO_LOG_NOT_OPERABLE);
        }
        DeliveryAutoLogDO latest = logMapper.selectLatest(previous.getOrderId(), true);
        if (!logId.equals(latest.getId()) || !(UNKNOWN.name().equals(latest.getStatus())
                || CONFLICT.name().equals(latest.getStatus()))) {
            throw exception(DELIVERY_AUTO_LOG_NOT_OPERABLE);
        }
        logMapper.updateById(new DeliveryAutoLogDO().setId(logId).setStatus(FAILED.name())
                .setNextSyncTime(LocalDateTime.now()).setResponseCode("MANUAL_VERIFIED")
                .setResponseMessage("运营已在平台核实寄件单不存在或已取消"));
    }

    static void markFailure(DeliveryAutoLogDO update, DeliveryAutoStatusEnum status, String code, String message) {
        update.setStatus(status.name()).setResponseCode(code).setResponseMessage(message);
        if (status == FAILED || status == CONFLICT) {
            update.setNotificationStatus("PENDING");
        }
    }

    static boolean isEligible(TradeOrderDO order) {
        return order != null && TradeOrderStatusEnum.isUndelivered(order.getStatus())
                && Boolean.TRUE.equals(order.getPayStatus())
                && Objects.equals(order.getRefundStatus(), TradeOrderRefundStatusEnum.NONE.getStatus())
                && Objects.equals(order.getDeliveryType(), DeliveryTypeEnum.EXPRESS.getType());
    }

    static boolean isEligible(List<TradeOrderItemDO> items) {
        return !items.isEmpty() && items.stream()
                .allMatch(item -> TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus()));
    }

    public record Reserved(TradeOrderDO order, List<TradeOrderItemDO> items, DeliveryAutoConfigDO config,
                           DeliveryAutoLogDO log) {
    }

}
