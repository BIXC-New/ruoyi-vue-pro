package cn.iocoder.yudao.module.trade.controller.app.order;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;

import cn.iocoder.yudao.module.member.framework.age.MemberAgeGuard;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.pay.api.notify.dto.PayOrderNotifyReqDTO;
import cn.iocoder.yudao.module.pay.enums.order.PayOrderStatusEnum;
import cn.iocoder.yudao.module.trade.controller.app.base.TradeAppProductLocalizer;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.*;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.item.AppTradeOrderItemCommentCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.item.AppTradeOrderItemRespVO;
import cn.iocoder.yudao.module.trade.convert.order.TradeOrderConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryMessages;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import cn.iocoder.yudao.module.trade.service.price.TradePriceService;
import com.google.common.collect.Maps;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 App - 交易订单")
@RestController
@RequestMapping("/trade/order")
@Validated
@Slf4j
public class AppTradeOrderController {

    @Resource
    private TradeOrderUpdateService tradeOrderUpdateService;
    @Resource
    private TradeOrderQueryService tradeOrderQueryService;
    @Resource
    private DeliveryExpressService deliveryExpressService;
    @Resource
    private LocalDeliveryService localDeliveryService;
    @Resource
    private AfterSaleService afterSaleService;
    @Resource
    private TradePriceService priceService;
    @Resource
    private TradeAppProductLocalizer productLocalizer;

    @Resource
    private TradeOrderProperties tradeOrderProperties;

    @MemberAgeGuard.Purchase
    @GetMapping("/settlement")
    @Operation(summary = "获得订单结算信息")
    public CommonResult<AppTradeOrderSettlementRespVO> settlementOrder(@Valid AppTradeOrderSettlementReqVO settlementReqVO) {
        AppTradeOrderSettlementRespVO settlement = tradeOrderUpdateService.settlementOrder(getLoginUserId(), settlementReqVO);
        productLocalizer.localize(settlement.getItems(), AppTradeOrderSettlementRespVO.Item::getSpuId,
                AppTradeOrderSettlementRespVO.Item::getSpuName, AppTradeOrderSettlementRespVO.Item::setSpuName,
                AppTradeOrderSettlementRespVO.Item::getProperties);
        return success(settlement);
    }

    @GetMapping("/settlement-product")
    @Operation(summary = "获得商品结算信息", description = "用于商品列表、商品详情，获得参与活动后的价格信息")
    @Parameter(name = "spuIds", description = "商品 SPU 编号数组")
    @PermitAll
    public CommonResult<List<AppTradeProductSettlementRespVO>> settlementProduct(@RequestParam("spuIds") List<Long> spuIds) {
        return success(priceService.calculateProductPrice(getLoginUserId(), spuIds));
    }

    @MemberAgeGuard.Purchase
    @PostMapping("/create")
    @Operation(summary = "创建订单")
    @ApiAccessLog(requestEnable = false, sanitizeKeys = {"clientRequestId", "remark", "receiverName", "receiverMobile"})
    public CommonResult<AppTradeOrderCreateRespVO> createOrder(@Valid @RequestBody AppTradeOrderCreateReqVO createReqVO) {
        TradeOrderDO order;
        try {
            order = tradeOrderUpdateService.createOrder(getLoginUserId(), createReqVO);
        } catch (ServiceException ex) {
            throw LocalDeliveryMessages.localizeException(ex);
        }
        return success(new AppTradeOrderCreateRespVO().setId(order.getId()).setPayOrderId(order.getPayOrderId()));
    }

    @PostMapping("/update-paid")
    @Operation(summary = "更新订单为已支付") // 由 pay-module 支付服务，进行回调，可见 PayNotifyJob
    @PermitAll
    public CommonResult<Boolean> updateOrderPaid(@RequestBody PayOrderNotifyReqDTO notifyReqDTO) {
        tradeOrderUpdateService.updateOrderPaid(Long.valueOf(notifyReqDTO.getMerchantOrderId()),
                notifyReqDTO.getPayOrderId());
        return success(true);
    }

    @GetMapping("/get-detail")
    @Operation(summary = "获得交易订单")
    @Parameters({
            @Parameter(name = "id", description = "交易订单编号"),
            @Parameter(name = "sync", description = "是否同步支付状态", example = "true"),
            @Parameter(name = "syncChannel", description = "同步时是否查询渠道", example = "false")
    })
    public CommonResult<AppTradeOrderDetailRespVO> getOrderDetail(@RequestParam("id") Long id,
                                                                  @RequestParam(value = "sync", required = false) Boolean sync,
                                                                  @RequestParam(value = "syncChannel", defaultValue = "false") boolean syncChannel) {
        // 1.1 查询订单
        TradeOrderDO order = tradeOrderQueryService.getOrder(getLoginUserId(), id);
        if (order == null) {
            return success(null);
        }
        Integer payOrderStatus = null;
        if (Boolean.TRUE.equals(sync)
                && TradeOrderStatusEnum.isUnpaid(order.getStatus()) && !Boolean.TRUE.equals(order.getPayStatus())) {
            payOrderStatus = tradeOrderUpdateService.syncOrderPayStatusQuietly(
                    order.getId(), order.getPayOrderId(), syncChannel);
            if (PayOrderStatusEnum.isSuccess(payOrderStatus)) {
                order = tradeOrderQueryService.getOrder(getLoginUserId(), id);
                if (order == null) {
                    return success(null);
                }
            }
        }

        // 2.1 查询订单项
        List<TradeOrderItemDO> orderItems = tradeOrderQueryService.getOrderItemListByOrderId(order.getId());
        // 2.2 查询物流公司
        DeliveryExpressDO express = order.getLogisticsId() != null && order.getLogisticsId() > 0 ?
                deliveryExpressService.getDeliveryExpress(order.getLogisticsId()) : null;
        // 2.3 最终组合
        AppTradeOrderDetailRespVO response = TradeOrderConvert.INSTANCE.convert02(order, orderItems,
                tradeOrderProperties, express);
        response.setPayOrderStatus(payOrderStatus);
        if (DeliveryTypeEnum.isLocal(order.getDeliveryType())) {
            DeliveryAutoLogDO entry = localDeliveryService.getLatestLogs(List.of(order.getId())).get(order.getId());
            response.setLocalDelivery(localDeliveryService.getDeliveryView(order, entry));
        }
        localizeOrderItems(response.getItems());
        return success(response);
    }

    @GetMapping("/get-express-track-list")
    @Operation(summary = "获得交易订单的物流轨迹")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<List<AppOrderExpressTrackRespDTO>> getOrderExpressTrackList(@RequestParam("id") Long id) {
        return success(TradeOrderConvert.INSTANCE.convertList02(
                tradeOrderQueryService.getExpressTrackList(id, getLoginUserId())));
    }

    @GetMapping("/page")
    @Operation(summary = "获得交易订单分页")
    public CommonResult<PageResult<AppTradeOrderPageItemRespVO>> getOrderPage(AppTradeOrderPageReqVO reqVO) {
        // 查询订单
        PageResult<TradeOrderDO> pageResult = tradeOrderQueryService.getOrderPage(getLoginUserId(), reqVO);
        // 查询订单项
        List<TradeOrderItemDO> orderItems = tradeOrderQueryService.getOrderItemListByOrderId(
                convertSet(pageResult.getList(), TradeOrderDO::getId));
        // 最终组合
        PageResult<AppTradeOrderPageItemRespVO> response = TradeOrderConvert.INSTANCE.convertPage02(pageResult, orderItems);
        List<Long> localOrderIds = pageResult.getList().stream()
                .filter(order -> DeliveryTypeEnum.isLocal(order.getDeliveryType()))
                .map(TradeOrderDO::getId).toList();
        if (!localOrderIds.isEmpty()) {
            Map<Long, DeliveryAutoLogDO> entries = localDeliveryService.getLatestLogs(localOrderIds);
            Map<Long, TradeOrderDO> orders = cn.iocoder.yudao.framework.common.util.collection.CollectionUtils
                    .convertMap(pageResult.getList(), TradeOrderDO::getId);
            response.getList().stream().filter(order -> DeliveryTypeEnum.isLocal(order.getDeliveryType()))
                    .forEach(order -> order.setLocalDeliveryStatus(localDeliveryService
                            .getDeliveryStatus(orders.get(order.getId()), entries.get(order.getId()))));
        }
        localizeOrderItems(response.getList().stream()
                .map(AppTradeOrderPageItemRespVO::getItems).filter(Objects::nonNull)
                .flatMap(List::stream).collect(Collectors.toList()));
        return success(response);
    }

    @GetMapping("/get-count")
    @Operation(summary = "获得交易订单数量")
    public CommonResult<Map<String, Long>> getOrderCount() {
        Map<String, Long> orderCount = Maps.newLinkedHashMapWithExpectedSize(5);
        // 全部
        orderCount.put("allCount", tradeOrderQueryService.getOrderCount(getLoginUserId(), null, null));
        // 待付款（未支付）
        orderCount.put("unpaidCount", tradeOrderQueryService.getOrderCount(getLoginUserId(),
                TradeOrderStatusEnum.UNPAID.getStatus(), null));
        // 待发货
        orderCount.put("undeliveredCount", tradeOrderQueryService.getOrderCount(getLoginUserId(),
                TradeOrderStatusEnum.UNDELIVERED.getStatus(), null));
        // 待收货
        orderCount.put("deliveredCount", tradeOrderQueryService.getOrderCount(getLoginUserId(),
                TradeOrderStatusEnum.DELIVERED.getStatus(), null));
        // 待评价
        orderCount.put("uncommentedCount", tradeOrderQueryService.getOrderCount(getLoginUserId(),
                TradeOrderStatusEnum.COMPLETED.getStatus(), false));
        // 售后数量
        orderCount.put("afterSaleCount", afterSaleService.getApplyingAfterSaleCount(getLoginUserId()));
        return success(orderCount);
    }

    @PutMapping("/receive")
    @Operation(summary = "确认交易订单收货")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<Boolean> receiveOrder(@RequestParam("id") Long id) {
        try {
            tradeOrderUpdateService.receiveOrderByMember(getLoginUserId(), id);
        } catch (ServiceException ex) {
            throw LocalDeliveryMessages.localizeException(ex);
        }
        return success(true);
    }

    @DeleteMapping("/cancel")
    @Operation(summary = "取消交易订单")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<Boolean> cancelOrder(@RequestParam("id") Long id) {
        tradeOrderUpdateService.cancelOrderByMember(getLoginUserId(), id);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除交易订单")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<Boolean> deleteOrder(@RequestParam("id") Long id) {
        tradeOrderUpdateService.deleteOrder(getLoginUserId(), id);
        return success(true);
    }

    // ========== 订单项 ==========

    @GetMapping("/item/get")
    @Operation(summary = "获得交易订单项")
    @Parameter(name = "id", description = "交易订单项编号")
    public CommonResult<AppTradeOrderItemRespVO> getOrderItem(@RequestParam("id") Long id) {
        TradeOrderItemDO item = tradeOrderQueryService.getOrderItem(getLoginUserId(), id);
        AppTradeOrderItemRespVO result = TradeOrderConvert.INSTANCE.convert03(item);
        if (result != null) {
            localizeOrderItems(Collections.singletonList(result));
        }
        return success(result);
    }

    private void localizeOrderItems(List<AppTradeOrderItemRespVO> items) {
        productLocalizer.localize(items, AppTradeOrderItemRespVO::getSpuId, AppTradeOrderItemRespVO::getSpuName,
                AppTradeOrderItemRespVO::setSpuName, AppTradeOrderItemRespVO::getProperties);
    }

    @PostMapping("/item/create-comment")
    @Operation(summary = "创建交易订单项的评价")
    public CommonResult<Long> createOrderItemComment(@RequestBody AppTradeOrderItemCommentCreateReqVO createReqVO) {
        return success(tradeOrderUpdateService.createOrderItemCommentByMember(getLoginUserId(), createReqVO));
    }

}
