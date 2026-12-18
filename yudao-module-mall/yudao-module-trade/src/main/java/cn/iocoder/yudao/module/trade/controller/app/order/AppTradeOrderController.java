package cn.iocoder.yudao.module.trade.controller.app.order;

import cn.iocoder.yudao.module.system.framework.paid.PaidApi;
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

@Tag(name = "用户 App - 交易订单", description = "供商城买家使用，涵盖交易订单相关接口。涉及个人记录的操作按当前账户范围处理。")
@RestController
@RequestMapping("/trade/order")
@Validated
@Slf4j
public class AppTradeOrderController {

    @Resource
    private cn.iocoder.yudao.module.trade.service.payment.MallAppPaymentService mallAppPayment;

    @GetMapping("/payment-channels")
    @Operation(summary="获取商城支付渠道",description="按本次商城应用或当前会员的历史支付订单返回可用渠道。")
    public CommonResult<cn.iocoder.yudao.module.trade.service.payment.MallAppPaymentService.Channels> paymentChannels(
            @io.swagger.v3.oas.annotations.Parameter(description="用于付款的原支付订单编号，结算前可不填")
            @RequestParam(value="payOrderId", required=false) Long payOrderId) {
        return success(mallAppPayment.channels(payOrderId, getLoginUserId()));
    }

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
    @Operation(summary = "获得订单结算信息", description = "使用场景：下单前预览。商品行使用 SKU 编号和购买件数，或已有购物车项编号；购物车与收件地址按当前会员归属核验。积分开关、优惠券、配送方式会影响应付金额，金额单位分。只读业务结果，不创建订单、不扣库存、不付款；可以重新计算，报价不是付款承诺。")
    public CommonResult<AppTradeOrderSettlementRespVO> settlementOrder(@Valid AppTradeOrderSettlementReqVO settlementReqVO) {
        AppTradeOrderSettlementRespVO settlement = tradeOrderUpdateService.settlementOrder(getLoginUserId(), settlementReqVO);
        productLocalizer.localize(settlement.getItems(), AppTradeOrderSettlementRespVO.Item::getSpuId,
                AppTradeOrderSettlementRespVO.Item::getSpuName, AppTradeOrderSettlementRespVO.Item::setSpuName,
                AppTradeOrderSettlementRespVO.Item::getProperties);
        return success(settlement);
    }

    @GetMapping("/settlement-product")
    @Operation(summary = "获得商品结算信息", description = "查询公开上架商品在当前会员或访客上下文中的活动售价，不生成订单或预支付。")
    @Parameter(name = "spuIds", description = "商品 SPU 编号数组")
    @PermitAll
    public CommonResult<List<AppTradeProductSettlementRespVO>> settlementProduct(@RequestParam("spuIds") List<Long> spuIds) {
        return success(priceService.calculateProductPrice(getLoginUserId(), spuIds));
    }

    @MemberAgeGuard.Purchase
    @PostMapping("/create")
    @Operation(summary = "创建订单", description = "使用场景：会员确认商品、地址、优惠后下单。clientRequestId 为本次确认的 UUID v4，商品行数量为正整数，配送方式 deliveryType 当前仅 1（普通快递）；服务端计算金额。会创建订单并执行相应库存、优惠和预支付处理；返回订单编号及相应支付单编号，不表示已付款。超时应以完全相同请求和同一编号重试；内容变化须重新确认并换编号。")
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
    @Operation(summary = "接收订单付款结果", description = "仅供支付服务回写，不作为买家付款或 AI 工具入口。请求关联商户订单编号和支付单编号；服务端核对成功状态、金额（分）及订单状态后才推进并排队发送系统消息。重复确认已入账的同一笔付款不重复处理；已关闭订单不会据此重新履约。")
    // 由 pay-module 支付服务，进行回调，可见 PayNotifyJob
    @PermitAll
    public CommonResult<Boolean> updateOrderPaid(@RequestBody PayOrderNotifyReqDTO notifyReqDTO) {
        tradeOrderUpdateService.updateOrderPaid(Long.valueOf(notifyReqDTO.getMerchantOrderId()),
                notifyReqDTO.getPayOrderId());
        return success(true);
    }

    @GetMapping("/get-detail")
    @Operation(summary = "获得交易订单", description = "用于查询当前会员自己的订单、商品行与配送信息。id 为交易订单编号，sync=true 时可同步付款结果；syncChannel 用于控制是否核验支付渠道。默认查询不产生新的扣款；开启同步可能读取渠道并更新本地支付状态。查询响应的支付或物流状态不等于实物已签收。")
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

    @PaidApi(PaidApi.Resource.TRACKING)
    @GetMapping("/get-express-track-list")
    @Operation(summary = "获得交易订单的物流轨迹", description = "用于跟踪当前会员自己的订单。id 为交易订单编号；无运单则返回空列表，缓存未命中时可能查询快递服务商。只读取轨迹，不确认收货；缓存或最新一条文案都不能替代商城收货状态。避免高频重复查询。")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<List<AppOrderExpressTrackRespDTO>> getOrderExpressTrackList(@RequestParam("id") Long id) {
        return success(TradeOrderConvert.INSTANCE.convertList02(
                tradeOrderQueryService.getExpressTrackList(id, getLoginUserId())));
    }

    @GetMapping("/page")
    @Operation(summary = "获得交易订单分页", description = "分页返回当前会员自己的订单及商品行，支持按订单状态等条件筛选。")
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
    @Operation(summary = "获得交易订单数量", description = "统计当前会员的全部、待付款、待发货、待收货、待评价订单以及处理中售后数量。")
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
    @Operation(summary = "确认交易订单收货", description = "仅当前会员可确认自己的待收货订单，成功后更新交易状态。")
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
    @Operation(summary = "取消交易订单", description = "仅取消当前会员自己的待付款订单；服务端核对付款结果，不能代替已付款订单的售后退款。")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<Boolean> cancelOrder(@RequestParam("id") Long id) {
        tradeOrderUpdateService.cancelOrderByMember(getLoginUserId(), id);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除交易订单", description = "隐藏当前会员自己的已取消订单；尚待关单或核对支付结果的订单不能删除。")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<Boolean> deleteOrder(@RequestParam("id") Long id) {
        tradeOrderUpdateService.deleteOrder(getLoginUserId(), id);
        return success(true);
    }

    // ========== 订单项 ==========

    @GetMapping("/item/get")
    @Operation(summary = "获得交易订单项", description = "仅查询当前会员自己的订单商品行，用于售后和评价入口。")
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
    @Operation(summary = "创建交易订单项的评价", description = "为当前会员已完成且符合评价条件的商品行提交评价；已评价或不符合履约条件的商品行不重复评价。")
    public CommonResult<Long> createOrderItemComment(@RequestBody AppTradeOrderItemCommentCreateReqVO createReqVO) {
        return success(tradeOrderUpdateService.createOrderItemCommentByMember(getLoginUserId(), createReqVO));
    }

}
