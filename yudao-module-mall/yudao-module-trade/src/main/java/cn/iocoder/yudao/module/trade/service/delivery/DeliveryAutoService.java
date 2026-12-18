package cn.iocoder.yudao.module.trade.service.delivery;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.framework.ip.core.utils.AreaUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuRespDTO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto.DeliveryAutoLogPageReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto.DeliveryAutoLogRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryAutoLogMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Event;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.DeliveryShipmentClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.DeliveryShipmentClient.Parcel;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.DeliveryShipmentClient.Quote;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.DeliveryShipmentClient.Result;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.DeliveryShipmentException;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.Kd100DeliveryShipmentClient;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryAutoTransactions.Reserved;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_AUTO_LOG_NOT_OPERABLE;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_AUTO_ORDER_NOT_ELIGIBLE;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_DELIVERY_FAIL_COMBINATION_RECORD_STATUS_NOT_SUCCESS;
import static cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum.*;

@Service
@Slf4j
public class DeliveryAutoService {

    @Resource
    private DeliveryAutoLogMapper logMapper;
    @Resource
    private TradeOrderMapper orderMapper;
    @Resource
    private DeliveryExpressMapper expressMapper;
    @Resource
    private ProductSkuApi skuApi;
    @Resource
    private DeliveryAutoConfigService configService;
    @Resource
    private DeliveryAutoTransactions transactions;
    @Resource
    private List<DeliveryShipmentClient> shipmentClients;

    @Resource
    private LocalDeliveryService localDeliveryService;

    public PageResult<DeliveryAutoLogRespVO> getLogPage(DeliveryAutoLogPageReqVO req) {
        PageResult<DeliveryAutoLogDO> page = logMapper.selectPage(req);
        return new PageResult<>(page.getList().stream().map(this::toLogResponse).toList(), page.getTotal());
    }

    public OrderShipmentStatus getOrderStatus(Long orderId) {
        DeliveryAutoConfigDO config = configService.getCurrent();
        DeliveryAutoLogDO latest = logMapper.selectLatest(orderId, false);
        return new OrderShipmentStatus(config != null && Boolean.TRUE.equals(config.getEnabled()),
                toLogResponse(latest));
    }

    public record OrderShipmentStatus(boolean enabled, DeliveryAutoLogRespVO latest) {
    }

    private DeliveryAutoLogRespVO toLogResponse(DeliveryAutoLogDO entry) {
        DeliveryAutoLogRespVO response = BeanUtils.toBean(entry, DeliveryAutoLogRespVO.class);
        if (entry != null && DeliveryTypeEnum.isLocal(entry.getDeliveryType())) {
            response.setLocalEvents(JsonUtils.parseArray(entry.getLocalDeliveryHistory(), Event.class));
        }
        return response;
    }

    public DeliveryAutoLogRespVO submit(Long orderId) {
        Reserved reserved = transactions.reserve(orderId, true);
        if (reserved == null) {
            throw exception(DELIVERY_AUTO_ORDER_NOT_ELIGIBLE);
        }
        submit(reserved, getCarriers(reserved.config(), getEnabledCarriers()));
        sendFailureNotice(reserved.log().getId());
        return BeanUtils.toBean(logMapper.selectById(reserved.log().getId()), DeliveryAutoLogRespVO.class);
    }

    public String processPending() {
        List<DeliveryAutoLogDO> dueLogs = logMapper.selectDue(LocalDateTime.now());
        Map<String, DeliveryAutoConfigDO> configs = configService
                .getByProviders(dueLogs.stream().map(DeliveryAutoLogDO::getProvider).distinct().toList())
                .stream().collect(Collectors.toMap(DeliveryAutoConfigDO::getProvider, config -> config));
        for (DeliveryAutoLogDO due : dueLogs) {
            DeliveryAutoConfigDO config = configs.get(due.getProvider());
            if (config != null) {
                independently(due.getId(), () -> sync(due, config));
            }
        }
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(30);
        logMapper.selectOverdueUnknownIds(cutoff)
                .forEach(id -> independently(id, () -> transactions.notifyOverdueUnknown(id, cutoff)));
        logMapper.selectPendingNotificationIds().forEach(id -> independently(id, () -> sendFailureNotice(id)));
        int submitted = configService.getCurrent() != null ? submitPending(getEnabledCarriers()) : 0;
        return "提交寄件 " + submitted + " 单，检查寄件 " + dueLogs.size() + " 单";
    }

    private int submitPending(List<DeliveryExpressDO> carriers) {
        int submitted = 0;
        long cursor = 0L;
        for (int page = 0; page < 20 && submitted < 10; page++) {
            List<TradeOrderDO> candidates = orderMapper.selectAutoDeliveryCandidates(cursor);
            if (candidates.isEmpty()) {
                break;
            }
            for (TradeOrderDO candidate : candidates) {
                cursor = candidate.getId();
                if (submitCandidate(candidate.getId(), carriers) && ++submitted >= 10) {
                    break;
                }
            }
        }
        return submitted;
    }

    private boolean submitCandidate(Long orderId, List<DeliveryExpressDO> carriers) {
        try {
            Reserved reserved = transactions.reserve(orderId, false);
            if (reserved == null) {
                return false;
            }
            submit(reserved, getCarriers(reserved.config(), carriers));
            sendFailureNotice(reserved.log().getId());
            return true;
        } catch (ServiceException ex) {
            if (!ORDER_DELIVERY_FAIL_COMBINATION_RECORD_STATUS_NOT_SUCCESS.getCode().equals(ex.getCode())) {
                log.warn("[submitCandidate][订单({}) 寄件处理失败，错误码({})]", orderId, ex.getCode());
            }
        } catch (RuntimeException ex) {
            log.warn("[submitCandidate][订单({}) 寄件处理异常({})]", orderId, ex.getClass().getSimpleName());
        }
        return false;
    }

    private void submit(Reserved reserved, Map<String, DeliveryExpressDO> carriers) {
        DeliveryAutoLogDO update = new DeliveryAutoLogDO().setId(reserved.log().getId())
                .setNextSyncTime(LocalDateTime.now().plusMinutes(1));
        LocalDateTime expectedSyncTime = reserved.log().getNextSyncTime();
        boolean submitted = false;
        try {
            Parcel parcel = buildParcel(reserved);
            DeliveryShipmentClient client = getClient(reserved.config().getProvider());
            List<String> allowed = carriers.entrySet().stream()
                    .filter(entry -> reserved.config().getExpressIds().contains(entry.getValue().getId()))
                    .map(Map.Entry::getKey).sorted().toList();
            if (allowed.isEmpty()) {
                throw new DeliveryShipmentException("NO_CARRIER", "没有启用且可用的候选快递公司", true);
            }
            Quote quote = client.quote(reserved.config(), parcel, allowed).stream()
                    .filter(item -> allowed.contains(item.carrierCode()))
                    .min(Comparator.comparing(Quote::price).thenComparing(Quote::carrierCode))
                    .orElseThrow(() -> new DeliveryShipmentException("NO_QUOTE", "收寄地址没有可用报价", true));
            DeliveryExpressDO express = carriers.get(quote.carrierCode());
            update.setExpressId(express.getId()).setExpressCode(quote.carrierCode()).setExpressName(express.getName())
                    .setQuotedPrice(quote.price());
            LocalDateTime submissionDeadline = LocalDateTime.now().plusMinutes(6).truncatedTo(ChronoUnit.SECONDS);
            if (!transactions.prepareSubmission(new DeliveryAutoLogDO().setId(update.getId())
                    .setOrderId(reserved.order().getId()).setExpressId(update.getExpressId())
                    .setExpressCode(update.getExpressCode()).setExpressName(update.getExpressName())
                    .setQuotedPrice(update.getQuotedPrice()).setNextSyncTime(submissionDeadline), expectedSyncTime)) {
                throw new DeliveryShipmentException("ORDER_CHANGED", "提交前订单状态已变更，请复核", true);
            }
            Long tenantId = TenantContextHolder.getTenantId();
            String callbackUrl = reserved.config().getCallbackUrl() + "/"
                    + Objects.requireNonNullElse(tenantId, TenantUtils.GLOBAL_TENANT_ID) + "/" + update.getId();
            expectedSyncTime = submissionDeadline;
            String salt = reserved.log().getCallbackSalt();
            submitted = true;
            Result result = client.place(reserved.config(), parcel, quote, reserved.log().getRequestNo(), callbackUrl, salt);
            update.setStatus(ACCEPTED.name()).setPlatformTaskId(result.taskId()).setPlatformOrderId(result.platformOrderId())
                    .setLogisticsNo(result.logisticsNo()).setResponseCode(result.code()).setResponseMessage(result.message());
        } catch (DeliveryShipmentException ex) {
            DeliveryAutoTransactions.markFailure(update, !submitted || ex.isRejected() ? FAILED : UNKNOWN,
                    ex.getCode(), ex.getMessage());
        } catch (RuntimeException ex) {
            log.warn("[submit][寄件日志({}) 处理异常({})]", update.getId(), ex.getClass().getSimpleName());
            DeliveryAutoTransactions.markFailure(update, submitted ? UNKNOWN : FAILED,
                    "LOCAL_ERROR", submitted ? "寄件结果待核实，请查询快递平台" : "寄件准备失败，请检查订单和配置");
        }
        logMapper.completeProcessing(update, expectedSyncTime);
    }

    public void refresh(Long id) {
        DeliveryAutoLogDO row = logMapper.selectById(id);
        if (row != null && DeliveryTypeEnum.isLocal(row.getDeliveryType())) {
            localDeliveryService.refresh(row);
            return;
        }
        if (row == null || StrUtil.isBlank(row.getPlatformTaskId())
                || !List.of(ACCEPTED.name(), UNKNOWN.name(), CONFLICT.name()).contains(row.getStatus())) {
            throw exception(DELIVERY_AUTO_LOG_NOT_OPERABLE);
        }
        DeliveryAutoConfigDO config = configService.getByProvider(row.getProvider());
        if (config == null) {
            throw exception(DELIVERY_AUTO_LOG_NOT_OPERABLE);
        }
        sync(row, config);
        sendFailureNotice(id);
    }

    public void release(Long id) {
        DeliveryAutoLogDO row = logMapper.selectById(id);
        if (row != null && DeliveryTypeEnum.isLocal(row.getDeliveryType())) {
            throw exception(DELIVERY_AUTO_LOG_NOT_OPERABLE);
        }
        transactions.releaseAfterReconciliation(id);
    }

    public boolean acknowledgeCallback(Long id, String taskId, String signature, String param) {
        if (param == null || taskId == null || signature == null || param.length() > 32768 || !taskId.matches("[A-Za-z0-9_-]{1,64}") || !signature.matches("[A-Fa-f0-9]{32}")) {
            return false;
        }
        DeliveryAutoLogDO row = logMapper.selectById(id);
        if (row == null || DeliveryTypeEnum.isLocal(row.getDeliveryType())
                || !Kd100DeliveryShipmentClient.PROVIDER.equals(row.getProvider())
                || StrUtil.isBlank(row.getCallbackSalt())
                || !Kd100DeliveryShipmentClient.verifyCallback(param, signature, row.getCallbackSalt())) {
            return false;
        }
        JsonNode content = JsonUtils.parseTreeQuietly(param);
        String platformOrderId = content == null ? "" : content.path("data").path("orderId").asText("");
        if (!platformOrderId.matches("[A-Za-z0-9_-]{1,64}")) {
            return false;
        }
        if (row.getPlatformTaskId() != null) {
            return matchesCallback(row, taskId, platformOrderId);
        }
        // 回调只登记候选任务，不直接发货。实际发货前还要通过平台详情核对已签名的订单号。
        if (logMapper.acceptCallbackTask(id, taskId, platformOrderId, LocalDateTime.now())) {
            return true;
        }
        // 并发更新或进入终态时，只有已登记的同一任务才按重复回调确认。
        return matchesCallback(logMapper.selectById(id), taskId, platformOrderId);
    }

    private static boolean matchesCallback(DeliveryAutoLogDO row, String taskId, String platformOrderId) {
        return row != null && taskId.equals(row.getPlatformTaskId())
                && platformOrderId.equals(row.getPlatformOrderId());
    }

    private void sync(DeliveryAutoLogDO row, DeliveryAutoConfigDO config) {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime lease = now.plusMinutes(5);
        if (!logMapper.leaseSync(row, lease)) {
            return;
        }
        if (StrUtil.isBlank(row.getPlatformTaskId())) {
            recoverWithoutTask(row, lease, now);
            return;
        }

        Result detail;
        try {
            detail = getClient(row.getProvider()).detail(config, row.getPlatformTaskId());
        } catch (DeliveryShipmentException ex) {
            DeliveryAutoLogDO update = new DeliveryAutoLogDO().setId(row.getId())
                    .setResponseCode(ex.getCode()).setResponseMessage(ex.getMessage()).setNextSyncTime(now.plusMinutes(5));
            if (row.getCreateTime().isBefore(now.minusDays(3))
                    || StrUtil.equalsAny(ex.getCode(), "503", "600", "601")) {
                DeliveryAutoTransactions.markFailure(update, CONFLICT, ex.getCode(), ex.getMessage());
            }
            updateLeased(update, lease);
            return;
        }
        try {
            transactions.applyDetail(row, lease, detail);
        } catch (RuntimeException ex) {
            log.warn("[sync][寄件日志({}) 回写订单失败({})]", row.getId(), ex.getClass().getSimpleName());
            DeliveryAutoLogDO update = new DeliveryAutoLogDO().setId(row.getId()).setPlatformStatus(detail.platformStatus())
                    .setLogisticsNo(detail.logisticsNo()).setPlatformOrderId(detail.platformOrderId());
            DeliveryAutoTransactions.markFailure(update, CONFLICT, "ORDER_WRITE_FAILED", "平台已返回结果，商城订单回写失败，请同步重试");
            updateLeased(update, lease);
        }
    }

    private void recoverWithoutTask(DeliveryAutoLogDO row, LocalDateTime lease, LocalDateTime now) {
        DeliveryAutoLogDO update = new DeliveryAutoLogDO().setId(row.getId());
        if (row.getExpressId() == null) {
            DeliveryAutoTransactions.markFailure(update, FAILED, "INTERRUPTED", "下单前任务中断，可以重试");
        } else if (row.getCreateTime().isBefore(now.minusDays(1))) {
            DeliveryAutoTransactions.markFailure(update, CONFLICT, "TASK_UNCONFIRMED", "未查明平台寄件结果，请到平台核实");
        } else if (PROCESSING.name().equals(row.getStatus())) {
            DeliveryAutoTransactions.markFailure(update, UNKNOWN, "SUBMISSION_UNCONFIRMED", "下单结果待核实，等待平台回调");
        } else {
            return;
        }
        updateLeased(update, lease);
    }

    private void updateLeased(DeliveryAutoLogDO update, LocalDateTime lease) {
        logMapper.update(update, new LambdaUpdateWrapper<DeliveryAutoLogDO>()
                .eq(DeliveryAutoLogDO::getId, update.getId())
                .eq(DeliveryAutoLogDO::getNextSyncTime, lease));
    }

    public void resendFailureNotice(Long id) {
        if (transactions.retryBlockedNotice(id)) {
            return;
        }
        if (logMapper.update(new LambdaUpdateWrapper<DeliveryAutoLogDO>()
                .eq(DeliveryAutoLogDO::getId, id).eq(DeliveryAutoLogDO::getNotificationStatus, "FAILED")
                .set(DeliveryAutoLogDO::getNotificationStatus, "PENDING")) != 1) {
            throw exception(DELIVERY_AUTO_LOG_NOT_OPERABLE);
        }
        sendFailureNotice(id);
    }

    private void sendFailureNotice(Long id) {
        try {
            transactions.notifyFailure(id);
        } catch (RuntimeException ex) {
            log.warn("[sendFailureNotice][寄件日志({}) 通知失败({})]", id, ex.getClass().getSimpleName());
            logMapper.update(new LambdaUpdateWrapper<DeliveryAutoLogDO>()
                    .eq(DeliveryAutoLogDO::getId, id).eq(DeliveryAutoLogDO::getNotificationStatus, "PENDING")
                    .set(DeliveryAutoLogDO::getNotificationStatus, "FAILED"));
        }
    }

    private Parcel buildParcel(Reserved reserved) {
        TradeOrderDO order = reserved.order();
        String area = order.getReceiverAreaId() == null ? null : AreaUtils.format(order.getReceiverAreaId(), "");
        if (StrUtil.hasBlank(area, order.getReceiverDetailAddress(), order.getReceiverName(), order.getReceiverMobile())) {
            throw new DeliveryShipmentException("ADDRESS_MISSING", "订单缺少完整的收件信息", true);
        }
        String address = area + order.getReceiverDetailAddress();
        if (address.getBytes(StandardCharsets.UTF_8).length > 300
                || reserved.config().getSenderAddress().getBytes(StandardCharsets.UTF_8).length > 300) {
            throw new DeliveryShipmentException("ADDRESS_TOO_LONG", "收寄地址超出平台长度限制", true);
        }

        String cargo = StrUtil.blankToDefault(reserved.items().get(0).getSpuName(), "商品");
        BigDecimal weight = calculateWeight(reserved.items(), reserved.config().getFallbackWeight());
        return new Parcel(order.getReceiverName(), order.getReceiverMobile(), address, StrUtil.maxLength(cargo, 40), weight);
    }

    private BigDecimal calculateWeight(List<TradeOrderItemDO> items, BigDecimal fallback) {
        List<Long> skuIds = items.stream().map(TradeOrderItemDO::getSkuId).distinct().toList();
        Map<Long, Double> weights = new HashMap<>();
        for (ProductSkuRespDTO sku : skuApi.getSkuList(skuIds)) {
            weights.put(sku.getId(), sku.getWeight());
        }
        BigDecimal total = BigDecimal.ZERO;
        for (TradeOrderItemDO item : items) {
            Double weight = weights.get(item.getSkuId());
            if (weight == null || !Double.isFinite(weight) || weight <= 0) {
                if (fallback != null) {
                    return fallback;
                }
                throw new DeliveryShipmentException("WEIGHT_MISSING", "商品缺少有效重量，请补齐 SKU 重量或配置整单兜底重量", true);
            }
            total = total.add(BigDecimal.valueOf(weight).multiply(BigDecimal.valueOf(item.getCount())));
        }
        return total.setScale(3, RoundingMode.CEILING);
    }

    private List<DeliveryExpressDO> getEnabledCarriers() {
        return expressMapper.selectListByStatus(CommonStatusEnum.ENABLE.getStatus());
    }

    private Map<String, DeliveryExpressDO> getCarriers(DeliveryAutoConfigDO config,
                                                       List<DeliveryExpressDO> companies) {
        Map<String, DeliveryExpressDO> carriers = new HashMap<>();
        for (DeliveryExpressDO company : companies) {
            if (config.getExpressIds().contains(company.getId()) && company.getCode().matches("[A-Za-z0-9_-]{1,32}")) {
                carriers.put(company.getCode().toLowerCase(Locale.ROOT), company);
            }
        }
        return carriers;
    }

    private DeliveryShipmentClient getClient(String provider) {
        return shipmentClients.stream().filter(client -> client.getProvider().equals(provider)).findFirst()
                .orElseThrow(() -> new DeliveryShipmentException("UNSUPPORTED_PROVIDER", "寄件平台未配置适配器", true));
    }

    private void independently(Long id, Runnable operation) {
        try {
            operation.run();
        } catch (RuntimeException ex) {
            log.warn("[processPending][寄件日志({}) 处理异常({})]", id, ex.getClass().getSimpleName());
        }
    }

}
