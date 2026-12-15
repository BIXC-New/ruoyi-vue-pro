package cn.iocoder.yudao.module.trade.service.order;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.date.LocalDateTimeUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.net.NetUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.spring.SpringUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.common.util.number.MoneyUtils;
import cn.iocoder.yudao.framework.common.util.object.ObjectUtils;
import cn.iocoder.yudao.module.member.api.address.MemberAddressApi;
import cn.iocoder.yudao.module.member.api.address.dto.MemberAddressRespDTO;
import cn.iocoder.yudao.module.pay.api.order.PayOrderApi;
import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderCreateReqDTO;
import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderRespDTO;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundRespDTO;
import cn.iocoder.yudao.module.pay.enums.order.PayOrderStatusEnum;
import cn.iocoder.yudao.module.pay.enums.refund.PayRefundStatusEnum;
import cn.iocoder.yudao.module.product.api.comment.ProductCommentApi;
import cn.iocoder.yudao.module.product.api.comment.dto.ProductCommentCreateReqDTO;
import cn.iocoder.yudao.module.promotion.api.combination.CombinationRecordApi;
import cn.iocoder.yudao.module.promotion.api.combination.dto.CombinationRecordRespDTO;
import cn.iocoder.yudao.module.promotion.enums.combination.CombinationRecordStatusEnum;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaSubscribeMessageSendReqDTO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderDeliveryReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderUpdateLogisticsReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderRemarkReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderUpdateAddressReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderUpdatePriceReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderSettlementReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderSettlementRespVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.item.AppTradeOrderItemCommentCreateReqVO;
import cn.iocoder.yudao.module.trade.convert.order.TradeOrderConvert;
import cn.iocoder.yudao.module.trade.service.price.TradeAppCheckoutLocalizer;
import cn.iocoder.yudao.module.trade.dal.dataobject.cart.CartDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryPickUpStoreDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeMoneyMapper;
import cn.iocoder.yudao.module.trade.service.exception.ClosedPaymentPolicy;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeCheckoutClaimMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoLogDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryAutoLogMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum;
import cn.iocoder.yudao.module.trade.dal.redis.no.TradeNoRedisDAO;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Dispatch;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Status;
import cn.iocoder.yudao.module.trade.enums.order.*;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.framework.order.core.annotations.TradeOrderLog;
import cn.iocoder.yudao.module.trade.framework.order.core.utils.TradeOrderLogUtils;
import cn.iocoder.yudao.module.trade.service.cart.CartService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryPickUpStoreService;
import cn.iocoder.yudao.module.trade.service.message.TradeMessageService;
import cn.iocoder.yudao.module.trade.service.message.TradeLifecycleEvent;
import static cn.iocoder.yudao.module.trade.service.message.TradeLifecycleEvent.Type.*;
import cn.iocoder.yudao.module.trade.service.order.handler.TradeOrderHandler;
import cn.iocoder.yudao.module.trade.service.price.TradePriceService;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateReqBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import cn.iocoder.yudao.module.trade.service.price.calculator.TradePriceCalculatorHelper;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.NotNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.*;
import static cn.iocoder.yudao.framework.common.util.date.LocalDateTimeUtils.minusTime;
import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;
import static cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils.getTerminal;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;
import static cn.iocoder.yudao.module.trade.enums.MessageTemplateConstants.WXA_ORDER_DELIVERY;

/**
 * 交易订单【写】Service 实现类
 *
 * @author LeeYan9
 * @since 2022-08-26
 */
@Service
@Slf4j
public class TradeOrderUpdateServiceImpl implements TradeOrderUpdateService {

    @Resource
    private TradeMoneyMapper tradeMoneyMapper;
    @Resource
    private TradeOrderMapper tradeOrderMapper;
    @Resource
    private DeliveryAutoLogMapper deliveryAutoLogMapper;
    @Resource
    private TradeOrderItemMapper tradeOrderItemMapper;
    @Resource
    private TradeCheckoutClaimMapper checkoutClaims;
    @Resource
    private TradeNoRedisDAO tradeNoRedisDAO;

    @Resource
    private List<TradeOrderHandler> tradeOrderHandlers;

    @Resource
    private CartService cartService;
    @Resource
    private TradePriceService tradePriceService;
    @Resource
    private TradeAppCheckoutLocalizer checkoutLocalizer;
    @Resource
    private DeliveryExpressService deliveryExpressService;
    @Resource
    private TradeMessageService tradeMessageService;
    @Resource
    private DeliveryPickUpStoreService pickUpStoreService;

    @Resource
    private PayOrderApi payOrderApi;
    @Resource
    private MemberAddressApi addressApi;
    @Resource
    private ProductCommentApi productCommentApi;
    @Resource
    public SocialClientApi socialClientApi;
    @Resource
    public PayRefundApi payRefundApi;
    @Resource
    private CombinationRecordApi combinationRecordApi;

    @Resource
    private TradeOrderProperties tradeOrderProperties;
    @Resource
    private cn.iocoder.yudao.module.trade.service.payment.MallAppPaymentService mallAppPayment;

    // =================== Order ===================

    @Override
    public AppTradeOrderSettlementRespVO settlementOrder(Long userId, AppTradeOrderSettlementReqVO settlementReqVO) {
        if (settlementReqVO.getDeliveryType() != null && !DeliveryTypeEnum.EXPRESS.getType().equals(settlementReqVO.getDeliveryType())) {
            throw exception(ORDER_CHECKOUT_EXPRESS_ONLY);
        }
        // 1. 获得收货地址
        MemberAddressRespDTO address = getAddress(userId, settlementReqVO.getAddressId());
        if (address != null) {
            settlementReqVO.setAddressId(address.getId());
        }

        // 2. 计算价格
        TradePriceCalculateRespBO calculateRespBO = calculatePrice(userId, settlementReqVO);

        // 3. 拼接返回
        checkoutLocalizer.localize(calculateRespBO, userId);
        return TradeOrderConvert.INSTANCE.convert(calculateRespBO, address);
    }

    /**
     * 获得用户地址
     *
     * @param userId    用户编号
     * @param addressId 地址编号
     * @return 地址
     */
    private MemberAddressRespDTO getAddress(Long userId, Long addressId) {
        if (addressId != null) {
            return addressApi.getAddress(addressId, userId);
        }
        return addressApi.getDefaultAddress(userId);
    }

    /**
     * 计算订单价格
     *
     * @param userId          用户编号
     * @param settlementReqVO 结算信息
     * @return 订单价格
     */
    private TradePriceCalculateRespBO calculatePrice(Long userId, AppTradeOrderSettlementReqVO settlementReqVO) {
        // 1. 如果来自购物车，则获得购物车的商品
        Set<Long> requestedCartIds = convertSet(settlementReqVO.getItems().stream()
                .filter(item -> item.getCartId() != null).toList(), AppTradeOrderSettlementReqVO.Item::getCartId);
        List<CartDO> cartList = requestedCartIds.isEmpty() ? List.of() : cartService.getCartList(userId, requestedCartIds);
        Set<Long> ownedCartIds = convertSet(cartList.stream()
                .filter(cart -> Objects.equals(userId, cart.getUserId())).toList(), CartDO::getId);
        if (!ownedCartIds.containsAll(requestedCartIds)) {
            throw exception(ORDER_CHECKOUT_CART_UNAVAILABLE);
        }

        // 2. 计算价格
        TradePriceCalculateReqBO calculateReqBO = TradeOrderConvert.INSTANCE.convert(userId, settlementReqVO, cartList);
        calculateReqBO.getItems().forEach(item -> Assert.isTrue(item.getSelected(), // 防御性编程，保证都是选中的
                "商品({}) 未设置为选中", item.getSkuId()));
        return tradePriceService.calculateOrderPrice(calculateReqBO);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_CREATE)
    public TradeOrderDO createOrder(Long userId, AppTradeOrderCreateReqVO createReqVO) {
        if (!DeliveryTypeEnum.EXPRESS.getType().equals(createReqVO.getDeliveryType())) {
            throw exception(ORDER_CHECKOUT_EXPRESS_ONLY);
        }
        Long tenantId = TenantContextHolder.getRequiredTenantId();
        String key = TradeCheckoutIntent.requireKey(createReqVO.getClientRequestId());
        Long mallAppId = cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext.current();
        String fingerprint = TradeCheckoutIntent.fingerprint(createReqVO, mallAppId);
        checkoutClaims.claim(tenantId, userId, key, fingerprint);
        TradeCheckoutClaimMapper.Claim claim = checkoutClaims.lock(tenantId, userId, key);
        if (claim == null) {
            throw new IllegalStateException("Checkout request claim missing");
        }
        if (!fingerprint.equals(claim.getFingerprint())) {
            throw exception(ORDER_CREATE_REQUEST_CONFLICT);
        }
        if (claim.getOrderId() != null) {
            // Only these two immutable IDs are used by the create response, even after a user hides the order.
            return new TradeOrderDO().setId(claim.getOrderId()).setUserId(userId)
                    .setPayOrderId(claim.getPayOrderId());
        }

        // 1.1 价格计算
        TradePriceCalculateRespBO calculateRespBO = calculatePrice(userId, createReqVO);
        // 1.2 构建订单
        TradeOrderDO order = buildTradeOrder(userId, createReqVO, calculateRespBO);
        List<TradeOrderItemDO> orderItems = buildTradeOrderItems(order, calculateRespBO);

        // 2. 订单创建前的逻辑
        tradeOrderHandlers.forEach(handler -> handler.beforeOrderCreate(order, orderItems));
        if (DeliveryTypeEnum.isLocal(order.getDeliveryType()) && order.getPayPrice() == 0
                && !Boolean.TRUE.equals(order.getPayStatus())) {
            order.setPayStatus(true).setPayTime(LocalDateTime.now())
                    .setStatus(TradeOrderStatusEnum.UNDELIVERED.getStatus());
        }

        var paymentRoute = mallAppId != null && order.getPayPrice() > 0 ? mallAppPayment.require(mallAppId) : null;
        // 3. 保存订单
        tradeOrderMapper.insert(order);
        orderItems.forEach(orderItem -> orderItem.setOrderId(order.getId()));
        tradeOrderItemMapper.insertBatch(orderItems);
        tradeOrderHandlers.forEach(handler -> handler.afterOrderPersist(order, orderItems));

        // 4. 订单创建后的逻辑
        afterCreateTradeOrder(order, orderItems, createReqVO, paymentRoute);
        if (checkoutClaims.complete(tenantId, userId, key, order.getId(), order.getPayOrderId()) != 1) {
            throw new IllegalStateException("Checkout request claim not completed");
        }
        tradeMessageService.publish(TradeLifecycleEvent.order(ORDER_CREATED, order));
        if (Boolean.TRUE.equals(order.getPayStatus())) {
            tradeMessageService.publish(TradeLifecycleEvent.order(ORDER_PAID, order));
        }
        return order;
    }

    private TradeOrderDO buildTradeOrder(Long userId, AppTradeOrderCreateReqVO createReqVO,
                                         TradePriceCalculateRespBO calculateRespBO) {
        TradeOrderDO order = TradeOrderConvert.INSTANCE.convert(userId, createReqVO, calculateRespBO);
        order.setType(calculateRespBO.getType());
        order.setNo(tradeNoRedisDAO.generate(TradeNoRedisDAO.TRADE_ORDER_NO_PREFIX));
        order.setStatus(TradeOrderStatusEnum.UNPAID.getStatus());
        order.setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        order.setProductCount(getSumValue(calculateRespBO.getItems(), TradePriceCalculateRespBO.OrderItem::getCount, Integer::sum));
        order.setUserIp(getClientIP()).setTerminal(getTerminal());
        // 使用 + 赠送优惠券
        order.setGiveCouponTemplateCounts(calculateRespBO.getGiveCouponTemplateCounts());
        // 支付 + 退款信息
        order.setAdjustPrice(0).setPayStatus(false);
        order.setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus()).setRefundPrice(0);
        // 物流信息
        order.setDeliveryType(createReqVO.getDeliveryType());
        if (Objects.equals(createReqVO.getDeliveryType(), DeliveryTypeEnum.LOCAL.getType())) {
            Dispatch dispatch = calculateRespBO.getLocalDeliveryDispatch();
            if (dispatch == null) {
                throw exception(DELIVERY_LOCAL_UNAVAILABLE, calculateRespBO.getLocalDeliveryUnavailableReason());
            }
            if (!Objects.equals(createReqVO.getExpectedLocalDeliveryFee(), dispatch.quote().fee())) {
                throw exception(DELIVERY_LOCAL_PRICE_CHANGED);
            }
            order.setReceiverName(dispatch.route().receiver().name())
                    .setReceiverMobile(dispatch.route().receiver().mobile())
                    .setReceiverAreaId(dispatch.route().receiver().areaId())
                    .setReceiverDetailAddress(dispatch.route().receiver().detail())
                    .setLocalDeliveryDispatch(JsonUtils.toJsonString(dispatch));
        } else if (Objects.equals(createReqVO.getDeliveryType(), DeliveryTypeEnum.EXPRESS.getType())) {
            MemberAddressRespDTO address = addressApi.getAddress(createReqVO.getAddressId(), userId);
            Assert.notNull(address, "地址({}) 不能为空", createReqVO.getAddressId()); // 价格计算时，已经计算
            order.setReceiverName(address.getName()).setReceiverMobile(address.getMobile())
                    .setReceiverAreaId(address.getAreaId()).setReceiverDetailAddress(address.getDetailAddress());
        } else if (Objects.equals(createReqVO.getDeliveryType(), DeliveryTypeEnum.PICK_UP.getType())) {
            order.setReceiverName(createReqVO.getReceiverName()).setReceiverMobile(createReqVO.getReceiverMobile());
            order.setPickUpVerifyCode(RandomUtil.randomNumbers(8)); // 随机一个核销码，长度为 8 位
        }
        return order;
    }

    private List<TradeOrderItemDO> buildTradeOrderItems(TradeOrderDO tradeOrderDO,
                                                        TradePriceCalculateRespBO calculateRespBO) {
        return TradeOrderConvert.INSTANCE.convertList(tradeOrderDO, calculateRespBO);
    }

    /**
     * 订单创建后，执行后置逻辑
     * <p>
     * 例如说：优惠劵的扣减、积分的扣减、支付单的创建等等
     *
     * @param order       订单
     * @param orderItems  订单项
     * @param createReqVO 创建订单请求
     */
    private void afterCreateTradeOrder(TradeOrderDO order, List<TradeOrderItemDO> orderItems,
                                       AppTradeOrderCreateReqVO createReqVO,
                                       cn.iocoder.yudao.module.trade.service.payment.MallAppPaymentService.Route route) {
        // 1. 执行订单创建后置处理器
        tradeOrderHandlers.forEach(handler -> handler.afterOrderCreate(order, orderItems));

        // 2. 删除购物车商品
        Set<Long> cartIds = convertSet(createReqVO.getItems(), AppTradeOrderSettlementReqVO.Item::getCartId);
        if (CollUtil.isNotEmpty(cartIds)) {
            cartService.deleteCart(order.getUserId(), cartIds);
        }

        // 3. 生成预支付
        // 特殊情况：积分兑换时，可能支付金额为零
        if (order.getPayPrice() > 0) {
            createPayOrder(order, orderItems, route);
        }

        // 4. 插入订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), null, order.getStatus());

        // TODO @LeeYan9: 是可以思考下, 订单的营销优惠记录, 应该记录在哪里, 微信讨论起来!
    }

    private void createPayOrder(TradeOrderDO order, List<TradeOrderItemDO> orderItems,
                                cn.iocoder.yudao.module.trade.service.payment.MallAppPaymentService.Route route) {
        // 创建支付单，用于后续的支付
        PayOrderCreateReqDTO payOrderCreateReqDTO = TradeOrderConvert.INSTANCE.convert(
                order, orderItems, tradeOrderProperties);
        if (route != null) {
            payOrderCreateReqDTO.setAppKey(route.appKey()).setMallAppId(route.appId())
                    .setMallPayAppId(route.payAppId()).setMallChannelId(route.channelId())
                    .setMallOrderNotifyUrl(route.orderNotifyUrl()).setMallRefundNotifyUrl(route.refundNotifyUrl());
        }
        Long payOrderId = payOrderApi.createOrder(payOrderCreateReqDTO);

        // 更新到交易单上
        tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId()).setPayOrderId(payOrderId));
        order.setPayOrderId(payOrderId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_PAY)
    public void updateOrderPaid(Long id, Long payOrderId) {
        // 1.1 校验订单是否存在
        TradeOrderDO order = validateOrderExists(id);
        if (payOrderId == null || ObjectUtil.notEqual(order.getPayOrderId(), payOrderId)) {
            log.warn("[updateOrderPaid][orderId({}) expectedPayOrderId({}) payOrderId({}) 支付单不匹配]",
                    id, order.getPayOrderId(), payOrderId);
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_ORDER_ID_ERROR);
        }
        if (Boolean.TRUE.equals(order.getPayStatus())) {
            return;
        }

        PayOrderRespDTO payOrder = validatePayOrderPaid(order, payOrderId);
        if (!TradeOrderStatusEnum.isUnpaid(order.getStatus())) {
            // 保留失败的支付通知任务，供运营核对资金。已关闭订单不得再次履约。
            log.error("[trade_payment_received_after_close][tenantId({}) orderId({}) payOrderId({}) status({})]",
                    TenantContextHolder.getTenantId(), id, payOrderId, order.getStatus());
            throw exception(ORDER_UPDATE_PAID_STATUS_NOT_UNPAID);
        }

        // 3. 更新 TradeOrderDO 状态为已支付，等待发货
        int updateCount = tradeOrderMapper.updateByIdAndStatus(id, order.getStatus(),
                new TradeOrderDO().setStatus(TradeOrderStatusEnum.UNDELIVERED.getStatus()).setPayStatus(true)
                        .setPayTime(payOrder.getSuccessTime() != null ? payOrder.getSuccessTime() : LocalDateTime.now())
                        .setPayChannelCode(payOrder.getChannelCode()));
        if (updateCount == 0) {
            throw exception(ORDER_UPDATE_PAID_STATUS_NOT_UNPAID);
        }

        // 4. 执行 TradeOrderHandler 的后置处理
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderId(id);
        tradeOrderHandlers.forEach(handler -> handler.afterPayOrder(order, orderItems));
        tradeMessageService.publish(TradeLifecycleEvent.order(ORDER_PAID, order));

        // 5. 记录订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), TradeOrderStatusEnum.UNDELIVERED.getStatus());
        TradeOrderLogUtils.setUserInfo(order.getUserId(), UserTypeEnum.MEMBER.getValue());
    }

    @Override
    public Integer syncOrderPayStatusQuietly(Long id, Long payOrderId, boolean syncChannel) {
        PayOrderRespDTO payOrder = payOrderApi.getOrder(payOrderId, syncChannel);
        if (payOrder == null) {
            return null;
        }
        if (PayOrderStatusEnum.isSuccess(payOrder.getStatus())) {
            try {
                getSelf().updateOrderPaid(id, payOrderId);
            } catch (Exception e) {
                log.warn("[trade_payment_sync_pending][orderId({}) payOrderId({})]", id, payOrderId, e);
            }
        }
        return payOrder.getStatus();
    }

    /**
     * 校验支付订单的合法性
     *
     * @param order      交易订单
     * @param payOrderId 支付订单编号
     * @return 支付订单
     */
    private PayOrderRespDTO validatePayOrderPaid(TradeOrderDO order, Long payOrderId) {
        // 1. 校验支付单是否存在
        PayOrderRespDTO payOrder = payOrderApi.getOrder(payOrderId);
        if (payOrder == null) {
            log.error("[validatePayOrderPaid][order({}) payOrder({}) 不存在，请进行处理！]", order.getId(), payOrderId);
            throw exception(ORDER_NOT_FOUND);
        }

        // 2.1 校验支付单已支付
        if (!PayOrderStatusEnum.isSuccess(payOrder.getStatus())) {
            log.warn("[validatePayOrderPaid][orderId({}) payOrderId({}) paymentStatus({}) 未确认付款]",
                    order.getId(), payOrderId, payOrder.getStatus());
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_ORDER_STATUS_NOT_SUCCESS);
        }
        // 2.2 校验支付金额一致
        if (ObjectUtil.notEqual(payOrder.getPrice(), order.getPayPrice())) {
            log.error("[validatePayOrderPaid][orderId({}) payOrderId({}) expectedAmount({}) actualAmount({})]",
                    order.getId(), payOrderId, order.getPayPrice(), payOrder.getPrice());
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_PRICE_NOT_MATCH);
        }
        // 2.2 校验支付订单匹配（二次）
        if (ObjectUtil.notEqual(payOrder.getMerchantOrderId(), order.getId().toString())) {
            log.error("[validatePayOrderPaid][orderId({}) payOrderId({}) 商户订单不匹配]",
                    order.getId(), payOrderId);
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_ORDER_ID_ERROR);
        }
        return payOrder;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_DELIVERY)
    public void deliveryOrder(TradeOrderDeliveryReqVO deliveryReqVO) {
        String logisticsNo = normalizeManualTracking(deliveryReqVO);
        deliveryReqVO.setLogisticsNo(logisticsNo);
        TradeOrderDO order = getOrderForDelivery(deliveryReqVO.getId());
        if (DeliveryTypeEnum.EXPRESS.getType().equals(order.getDeliveryType())
                && TradeOrderStatusEnum.isDelivered(order.getStatus())
                && sameWaybill(order, deliveryReqVO)) {
            return;
        }
        deliveryOrder(order, deliveryReqVO, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_UPDATE_LOGISTICS)
    public void updateOrderLogistics(TradeOrderUpdateLogisticsReqVO reqVO) {
        reqVO.setLogisticsNo(normalizeManualTracking(reqVO));
        String reason = StrUtil.trim(reqVO.getReason());
        if (StrUtil.isBlank(reason) || reason.length() > 100) {
            throw exception(ORDER_LOGISTICS_UPDATE_NOT_ALLOWED);
        }
        TradeOrderDO order = getOrderForDelivery(reqVO.getId());
        if (!DeliveryTypeEnum.EXPRESS.getType().equals(order.getDeliveryType())
                || !TradeOrderStatusEnum.isDelivered(order.getStatus())) {
            throw exception(ORDER_LOGISTICS_UPDATE_NOT_ALLOWED);
        }
        DeliveryAutoLogDO shipment = deliveryAutoLogMapper.selectLatest(order.getId(), true);
        if (shipment != null && (DeliveryAutoStatusEnum.SHIPPED.name().equals(shipment.getStatus())
                || DeliveryAutoStatusEnum.valueOf(shipment.getStatus()).blocksManualDelivery())) {
            throw exception(ORDER_LOGISTICS_UPDATE_NOT_ALLOWED);
        }
        if (sameWaybill(order, reqVO)) {
            return;
        }
        DeliveryExpressDO express = deliveryExpressService.validateDeliveryExpress(reqVO.getLogisticsId());
        DeliveryExpressDO oldExpress = order.getLogisticsId() != null && order.getLogisticsId() > 0
                ? deliveryExpressService.getDeliveryExpress(order.getLogisticsId()) : null;
        int updated = tradeOrderMapper.updateByIdAndStatus(order.getId(), order.getStatus(), new TradeOrderDO()
                .setLogisticsId(express.getId()).setLogisticsNo(reqVO.getLogisticsNo()));
        if (updated == 0) {
            throw exception(ORDER_LOGISTICS_UPDATE_NOT_ALLOWED);
        }
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus(), Map.of(
                "oldExpress", oldExpress == null ? "-" : oldExpress.getName(),
                "oldNo", StrUtil.blankToDefault(order.getLogisticsNo(), "-"),
                "newExpress", express.getName(), "newNo", reqVO.getLogisticsNo(), "reason", reason));
    }

    private String normalizeManualTracking(TradeOrderDeliveryReqVO request) {
        String logisticsNo = StrUtil.trim(request.getLogisticsNo());
        if (request.getLogisticsId() == null || request.getLogisticsId() <= 0
                || StrUtil.isBlank(logisticsNo) || logisticsNo.length() > 64
                || logisticsNo.chars().anyMatch(ch -> Character.isWhitespace(ch)
                        || Character.isSpaceChar(ch) || Character.isISOControl(ch))) {
            throw exception(ORDER_DELIVERY_TRACKING_REQUIRED);
        }
        return logisticsNo;
    }

    private boolean sameWaybill(TradeOrderDO order, TradeOrderDeliveryReqVO request) {
        return Objects.equals(order.getLogisticsId(), request.getLogisticsId())
                && Objects.equals(order.getLogisticsNo(), request.getLogisticsNo());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.SYSTEM_DELIVERY)
    public void deliveryOrderByShipment(TradeOrderDeliveryReqVO deliveryReqVO) {
        TradeOrderDO order = getOrderForDelivery(deliveryReqVO.getId());
        if (!TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
        }
        deliveryOrder(order, deliveryReqVO, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.SYSTEM_DELIVERY)
    public void deliveryLocalOrder(Long orderId, String platformOrderId) {
        TradeOrderDO order = getOrderForDelivery(orderId);
        if (!DeliveryTypeEnum.isLocal(order.getDeliveryType())
                || !TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
        }
        LocalDateTime deliveryTime = LocalDateTime.now();
        int updated = tradeOrderMapper.updateByIdAndStatus(orderId, order.getStatus(), new TradeOrderDO()
                .setStatus(TradeOrderStatusEnum.DELIVERED.getStatus()).setDeliveryTime(deliveryTime));
        if (updated == 0) {
            throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
        }
        TradeOrderLogUtils.setOrderInfo(orderId, order.getStatus(), TradeOrderStatusEnum.DELIVERED.getStatus(),
                Map.of("expressName", "同城配送", "logisticsNo", platformOrderId));
        order.setStatus(TradeOrderStatusEnum.DELIVERED.getStatus()).setDeliveryTime(deliveryTime);
        tradeOrderHandlers.forEach(handler -> handler.afterDeliveryOrder(order));
        tradeMessageService.publish(TradeLifecycleEvent.order(ORDER_SHIPPED, order));
    }

    private void deliveryOrder(TradeOrderDO order, TradeOrderDeliveryReqVO deliveryReqVO, boolean automatic) {
        if (!TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
        }
        // 校验是否为普通快递订单
        if (ObjectUtil.notEqual(order.getDeliveryType(), DeliveryTypeEnum.EXPRESS.getType())) {
            throw exception(ORDER_DELIVERY_FAIL_DELIVERY_TYPE_NOT_EXPRESS);
        }

        List<Long> excludedItemIds = List.of();
        if (automatic) {
            validateDeliveryRefundStatus(order);
        } else {
            validateNoActiveShipment(order.getId());
            if (Objects.equals(order.getRefundStatus(), TradeOrderRefundStatusEnum.ALL.getStatus())) {
                throw exception(ORDER_DELIVERY_NO_FULFILLABLE_ITEMS);
            }
            excludedItemIds = manualDeliveryExcludedItems(order.getId());
        }
        tradeOrderHandlers.forEach(handler -> handler.beforeDeliveryOrder(order));

        // 更新订单为已发货
        TradeOrderDO updateOrderObj = new TradeOrderDO();
        // 2.1 快递发货
        DeliveryExpressDO express = null;
        if (ObjectUtil.notEqual(deliveryReqVO.getLogisticsId(), TradeOrderDO.LOGISTICS_ID_NULL)) {
            express = deliveryExpressService.validateDeliveryExpress(deliveryReqVO.getLogisticsId());
            updateOrderObj.setLogisticsId(deliveryReqVO.getLogisticsId()).setLogisticsNo(deliveryReqVO.getLogisticsNo());
        } else {
            // 2.2 无需发货
            updateOrderObj.setLogisticsId(0L).setLogisticsNo("");
        }
        // 执行更新：以读取时的状态作为乐观锁条件，避免并发收货、取消后被覆盖
        updateOrderObj.setStatus(TradeOrderStatusEnum.DELIVERED.getStatus()).setDeliveryTime(LocalDateTime.now());
        int updateCount = tradeOrderMapper.updateByIdAndStatus(order.getId(), order.getStatus(), updateOrderObj);
        if (updateCount == 0) {
            throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
        }

        if (!excludedItemIds.isEmpty()) {
            tradeOrderItemMapper.markDeliveryExcluded(order.getId(), excludedItemIds);
        }

        // 记录订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), TradeOrderStatusEnum.DELIVERED.getStatus(),
                MapUtil.<String, Object>builder().put("expressName", express != null ? express.getName() : "")
                        .put("logisticsNo", express != null ? deliveryReqVO.getLogisticsNo() : "").build());

        // 4.2 发送订阅消息
        getSelf().sendDeliveryOrderMessage(order, deliveryReqVO);

        // 5. 处理订单发货后逻辑
        order.setLogisticsId(updateOrderObj.getLogisticsId()).setLogisticsNo(updateOrderObj.getLogisticsNo())
                .setStatus(updateOrderObj.getStatus()).setDeliveryTime(updateOrderObj.getDeliveryTime());
        tradeOrderHandlers.forEach(handler -> handler.afterDeliveryOrder(order));
        tradeMessageService.publish(TradeLifecycleEvent.order(ORDER_SHIPPED, order));
    }

    @Async
    public void sendDeliveryOrderMessage(TradeOrderDO order, TradeOrderDeliveryReqVO deliveryReqVO) {
        // 构建并发送模版消息
        Long orderId = order.getId();
        socialClientApi.sendWxaSubscribeMessage(new SocialWxaSubscribeMessageSendReqDTO()
                .setUserId(order.getUserId()).setUserType(UserTypeEnum.MEMBER.getValue())
                .setTemplateTitle(WXA_ORDER_DELIVERY)
                .setPage("pages/order/detail?id=" + orderId) // 订单详情页
                .addMessage("character_string3", String.valueOf(orderId)) // 订单编号
                .addMessage("phrase6", TradeOrderStatusEnum.DELIVERED.getName()) // 订单状态
                .addMessage("date4", LocalDateTimeUtil.formatNormal(LocalDateTime.now()))// 发货时间
                .addMessage("character_string5", StrUtil.blankToDefault(deliveryReqVO.getLogisticsNo(), "-")) // 快递单号
                .addMessage("thing9", order.getReceiverDetailAddress())); // 收货地址
    }

    // 调用方已锁定订单；与售后变更按订单、订单项顺序串行。
    private List<Long> manualDeliveryExcludedItems(Long orderId) {
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderIdForUpdate(orderId);
        if (orderItems.stream().anyMatch(item -> !TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus())
                && !Objects.equals(item.getAfterSaleStatus(), TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus()))) {
            throw exception(ORDER_DELIVERY_AFTER_SALE_PENDING);
        }
        if (orderItems.stream().noneMatch(item -> TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus()))) {
            throw exception(ORDER_DELIVERY_NO_FULFILLABLE_ITEMS);
        }
        return orderItems.stream()
                .filter(item -> !TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus()))
                .map(TradeOrderItemDO::getId).toList();
    }

    private void validateDeliveryRefundStatus(TradeOrderDO order) {
        if (ObjectUtil.notEqual(TradeOrderRefundStatusEnum.NONE.getStatus(), order.getRefundStatus())) {
            throw exception(ORDER_DELIVERY_FAIL_REFUND_STATUS_NOT_NONE);
        }
    }

    private TradeOrderDO getOrderForDelivery(Long id) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        return order;
    }

    private void validateNoActiveShipment(Long orderId) {
        DeliveryAutoLogDO shipment = deliveryAutoLogMapper.selectLatest(orderId, true);
        if (shipment != null && DeliveryAutoStatusEnum.valueOf(shipment.getStatus()).blocksManualDelivery()) {
            throw exception(DELIVERY_AUTO_ORDER_IN_PROGRESS);
        }
    }

    @NotNull
    private TradeOrderDO validateOrderExists(Long id) {
        // 校验订单是否存在
        TradeOrderDO order = tradeOrderMapper.selectById(id);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        return order;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_RECEIVE)
    public void receiveOrderByMember(Long userId, Long id) {
        // 校验并获得交易订单（可收货）
        TradeOrderDO order = validateOrderReceivable(userId, id);

        // 收货订单
        receiveOrder0(order);
    }

    @Override
    public int receiveOrderBySystem() {
        // 普通快递没有可信、绑定当前运单的持久签收凭证。超时、查不到轨迹或运输异常均不推定签收。
        // 暂仅同城配送可自动收货，普通快递由买家主动确认；定时任务不逐单调用外部物流。
        LocalDateTime expireTime = minusTime(tradeOrderProperties.getReceiveExpireTime());
        List<TradeOrderDO> orders = tradeOrderMapper.selectLocalAutoReceiveCandidates(
                TradeOrderStatusEnum.DELIVERED.getStatus(), expireTime);
        int count = 0;
        for (TradeOrderDO order : orders) {
            try {
                if (getSelf().receiveOrderBySystem(order)) {
                    count++;
                }
            } catch (Throwable e) {
                log.error("[receiveOrderBySystem][order({}) 自动收货订单异常]", order.getId(), e);
            }
        }
        return count;
    }

    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.SYSTEM_RECEIVE)
    public boolean receiveOrderBySystem(TradeOrderDO candidate) {
        // 售后申请、发货、收货的顺序一致：先锁主单，再按主键锁明细。候选对象可能已过期。
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(candidate.getId());
        if (order == null || !DeliveryTypeEnum.isLocal(order.getDeliveryType())
                || !TradeOrderStatusEnum.isDelivered(order.getStatus()) || order.getDeliveryTime() == null
                || !order.getDeliveryTime().isBefore(minusTime(tradeOrderProperties.getReceiveExpireTime()))) {
            return false;
        }
        List<TradeOrderItemDO> items = tradeOrderItemMapper.selectListByOrderIdForUpdate(order.getId());
        if (items.stream().noneMatch(TradeOrderUpdateServiceImpl::isFulfilledItem)
                || items.stream().anyMatch(TradeOrderUpdateServiceImpl::isUnresolvedAfterSale)) {
            return false;
        }
        receiveOrder0(order); // 同城仍需骑手已送达
        return true;
    }

    /**
     * 收货订单的核心实现
     *
     * @param order 订单
     */
    private void receiveOrder0(TradeOrderDO order) {
        if (DeliveryTypeEnum.isLocal(order.getDeliveryType())) {
            DeliveryAutoLogDO delivery = deliveryAutoLogMapper.selectLatest(order.getId(), false);
            if (delivery == null || !Status.DELIVERED.name().equals(delivery.getPlatformStatus())) {
                throw exception(DELIVERY_LOCAL_UNAVAILABLE, "骑手尚未确认送达");
            }
        }

        // 1. 更新 TradeOrderDO 状态为已完成
        LocalDateTime receiveTime = LocalDateTime.now();
        int updateCount = tradeOrderMapper.updateByIdAndStatus(order.getId(), order.getStatus(),
                new TradeOrderDO().setStatus(TradeOrderStatusEnum.COMPLETED.getStatus()).setReceiveTime(receiveTime));
        if (updateCount == 0) {
            throw exception(ORDER_RECEIVE_FAIL_STATUS_NOT_DELIVERED);
        }

        // 2. 插入订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), TradeOrderStatusEnum.COMPLETED.getStatus());

        // 3. 执行 TradeOrderHandler 后置处理
        order.setStatus(TradeOrderStatusEnum.COMPLETED.getStatus()).setReceiveTime(receiveTime);
        tradeOrderHandlers.forEach(handler -> handler.afterReceiveOrder(order));
    }

    /**
     * 校验交易订单满足可售货的条件
     * <p>
     * 1. 交易订单待收货
     *
     * @param userId 用户编号
     * @param id     交易订单编号
     * @return 交易订单
     */
    private TradeOrderDO validateOrderReceivable(Long userId, Long id) {
        // 校验订单是否存在
        TradeOrderDO order = tradeOrderMapper.selectByIdAndUserId(id, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        // 校验订单是否是待收货状态
        if (!TradeOrderStatusEnum.isDelivered(order.getStatus())) {
            throw exception(ORDER_RECEIVE_FAIL_STATUS_NOT_DELIVERED);
        }
        return order;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_CANCEL)
    public void cancelOrderByMember(Long userId, Long id) {
        // 1.1 校验存在
        TradeOrderDO order = tradeOrderMapper.selectOrderByIdAndUserId(id, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        // 1.2 校验状态
        if (ObjectUtil.notEqual(order.getStatus(), TradeOrderStatusEnum.UNPAID.getStatus())) {
            throw exception(ORDER_CANCEL_FAIL_STATUS_NOT_UNPAID);
        }
        if (isPaymentReceivedBeforeCancel(order)) {
            throw exception(ORDER_CANCEL_FAIL_STATUS_NOT_UNPAID);
        }

        // 2. 取消订单
        cancelOrder0(order, TradeOrderCancelTypeEnum.MEMBER_CANCEL);
    }

    @Override
    public int cancelOrderBySystem() {
        // 1. 查询过期的待支付订单
        LocalDateTime expireTime = minusTime(tradeOrderProperties.getPayExpireTime());
        List<TradeOrderDO> orders = tradeOrderMapper.selectListByStatusAndCreateTimeLt(
                TradeOrderStatusEnum.UNPAID.getStatus(), expireTime);
        if (CollUtil.isEmpty(orders)) {
            return 0;
        }

        // 2. 遍历执行，逐个取消
        int count = 0;
        for (TradeOrderDO order : orders) {
            try {
                if (getSelf().cancelOrderBySystem(order)) {
                    count++;
                }
            } catch (Throwable e) {
                log.error("[cancelOrderBySystem][order({}) 过期订单异常]", order.getId(), e);
            }
        }
        return count;
    }

    /**
     * 自动取消单个订单
     *
     * @param order 订单
     */
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.SYSTEM_CANCEL)
    public boolean cancelOrderBySystem(TradeOrderDO order) {
        if (isPaymentReceivedBeforeCancel(order)) {
            return false;
        }
        cancelOrder0(order, TradeOrderCancelTypeEnum.PAY_TIMEOUT);
        return true;
    }

    private boolean isPaymentReceivedBeforeCancel(TradeOrderDO order) {
        if (order.getPayOrderId() == null) {
            return false;
        }
        PayOrderRespDTO payOrder = payOrderApi.getOrder(order.getPayOrderId(), true);
        boolean received = payOrder != null && PayOrderStatusEnum.isSuccessOrRefund(payOrder.getStatus());
        if (received) {
            log.info("[trade_cancel_payment_received][orderId({}) payOrderId({}) paymentStatus({})]",
                    order.getId(), order.getPayOrderId(), payOrder.getStatus());
        }
        return received;
    }

    /**
     * 取消订单的核心实现
     *
     * @param order      订单
     * @param cancelType 取消类型
     */
    private void cancelOrder0(TradeOrderDO order, TradeOrderCancelTypeEnum cancelType) {
        // 1. 更新 TradeOrderDO 状态为已取消
        int updateCount = tradeOrderMapper.updateByIdAndStatus(order.getId(), order.getStatus(),
                new TradeOrderDO().setStatus(TradeOrderStatusEnum.CANCELED.getStatus())
                        .setCancelType(cancelType.getType()).setCancelTime(LocalDateTime.now()));
        if (updateCount == 0) {
            throw exception(ORDER_CANCEL_FAIL_STATUS_NOT_UNPAID);
        }

        // 2. 执行 TradeOrderHandler 的后置处理
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderId(order.getId());
        tradeOrderHandlers.forEach(handler -> handler.afterCancelOrder(order, orderItems));

        // 3. 增加订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), TradeOrderStatusEnum.CANCELED.getStatus());

        // 4. 关闭支付单
        closePayOrder(order.getId(), order.getPayOrderId(), cancelType);
    }

    /**
     * 注册事务提交后的支付单关闭任务
     *
     * @param orderId    交易订单编号
     * @param payOrderId 支付订单编号
     * @param cancelType 订单取消类型
     */
    private void closePayOrder(Long orderId, Long payOrderId, TradeOrderCancelTypeEnum cancelType) {
        if (!ObjectUtils.equalsAny(cancelType, TradeOrderCancelTypeEnum.MEMBER_CANCEL,
                TradeOrderCancelTypeEnum.PAY_TIMEOUT)
                || payOrderId == null || !TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        // 必须在事务提交后，再关闭支付单，避免交易事务回滚后支付单已经关闭
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

            @Override
            public void afterCommit() {
                // 异步的原因：避免阻塞当前事务，无需等待结果
                getSelf().closePayOrderAsync(orderId, payOrderId);
            }

        });
    }

    /**
     * 异步关闭订单关联的支付单
     *
     * @param orderId    交易订单编号
     * @param payOrderId 支付订单编号
     */
    @Async
    public void closePayOrderAsync(Long orderId, Long payOrderId) {
        try {
            payOrderApi.closeOrder(payOrderId);
        } catch (Throwable e) {
            log.error("[closePayOrderAsync][order({}) payOrder({}) 异步关闭支付单失败]", orderId, payOrderId, e);
        }
    }

    /**
     * 如果金额全部被退款，则取消订单
     * 如果还有未被退款的金额，则无需取消订单
     *
     * @param order       订单
     * @param refundPrice 退款金额
     */
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_CANCEL_AFTER_SALE)
    public void cancelOrderByAfterSale(TradeOrderDO order, Integer refundPrice) {
        // 1. 更新订单
        if (refundPrice < order.getPayPrice()) {
            return;
        }
        tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId())
                .setStatus(TradeOrderStatusEnum.CANCELED.getStatus())
                .setCancelType(TradeOrderCancelTypeEnum.AFTER_SALE_CLOSE.getType()).setCancelTime(LocalDateTime.now()));

        // 2. 执行 TradeOrderHandler 的后置处理
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderId(order.getId());
        tradeOrderHandlers.forEach(handler -> handler.afterCancelOrder(order, orderItems));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_DELETE)
    public void deleteOrder(Long userId, Long id) {
        // 1.1 校验存在
        TradeOrderDO order = tradeOrderMapper.selectOrderByIdAndUserId(id, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        // 1.2 校验状态
        if (ObjectUtil.notEqual(order.getStatus(), TradeOrderStatusEnum.CANCELED.getStatus())) {
            throw exception(ORDER_DELETE_FAIL_STATUS_NOT_CANCEL);
        }
        // 会员删除会软删除交易单，尚未完成关单/对账时必须保留异常台的数据源。
        if (!Boolean.TRUE.equals(order.getPayStatus()) && order.getPayOrderId() != null) {
            var receipts = tradeMoneyMapper.selectClosedPayments(TenantContextHolder.getRequiredTenantId(),
                    tradeOrderProperties.getPayAppKey(), List.of(id));
            if (receipts.size() != 1 || receipts.get(0).action() != ClosedPaymentPolicy.Action.RESOLVED) {
                throw exception(ORDER_PAYMENT_UNRESOLVED);
            }
        }
        // 2. 删除订单
        tradeOrderMapper.deleteById(id);

        // 3. 记录日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus());
    }

    @Override
    public void updateOrderRemark(TradeOrderRemarkReqVO reqVO) {
        // 校验并获得交易订单
        validateOrderExists(reqVO.getId());

        // 更新
        TradeOrderDO order = TradeOrderConvert.INSTANCE.convert(reqVO);
        tradeOrderMapper.updateById(order);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_UPDATE_PRICE)
    public void updateOrderPrice(TradeOrderUpdatePriceReqVO reqVO) {
        // 1.1 校验交易订单
        TradeOrderDO order = validateOrderExists(reqVO.getId());
        if (order.getPayStatus()) {
            throw exception(ORDER_UPDATE_PRICE_FAIL_PAID);
        }
        // 1.2 校验调价金额是否变化
        if (order.getAdjustPrice() > 0) {
            throw exception(ORDER_UPDATE_PRICE_FAIL_ALREADY);
        }
        // 1.3 支付价格不能为 0
        int newPayPrice = order.getPayPrice() + reqVO.getAdjustPrice();
        if (newPayPrice <= 0) {
            throw exception(ORDER_UPDATE_PRICE_FAIL_PRICE_ERROR);
        }

        // 2. 更新订单
        tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId())
                .setAdjustPrice(reqVO.getAdjustPrice() + order.getAdjustPrice()).setPayPrice(newPayPrice));

        // 3. 更新 TradeOrderItem，需要做 adjustPrice 的分摊
        List<TradeOrderItemDO> orderOrderItems = tradeOrderItemMapper.selectListByOrderId(order.getId());
        List<Integer> dividePrices = TradePriceCalculatorHelper.dividePrice2(orderOrderItems, reqVO.getAdjustPrice());
        List<TradeOrderItemDO> updateItems = new ArrayList<>();
        for (int i = 0; i < orderOrderItems.size(); i++) {
            TradeOrderItemDO item = orderOrderItems.get(i);
            updateItems.add(new TradeOrderItemDO().setId(item.getId())
                    .setAdjustPrice(item.getAdjustPrice() + dividePrices.get(i))
                    .setPayPrice(item.getPayPrice() + dividePrices.get(i)));
        }
        tradeOrderItemMapper.updateBatch(updateItems);

        // 4. 更新支付订单
        payOrderApi.updatePayOrderPrice(order.getPayOrderId(), newPayPrice);

        // 5. 记录订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus(),
                MapUtil.<String, Object>builder().put("oldPayPrice", MoneyUtils.fenToYuanStr(order.getPayPrice()))
                        .put("adjustPrice", MoneyUtils.fenToYuanStr(reqVO.getAdjustPrice()))
                        .put("newPayPrice", MoneyUtils.fenToYuanStr(newPayPrice)).build());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_UPDATE_ADDRESS)
    public void updateOrderAddress(TradeOrderUpdateAddressReqVO reqVO) {
        // 与寄件任务共用订单行锁，确保平台使用已确认的收件地址。
        TradeOrderDO order = getOrderForDelivery(reqVO.getId());
        if (DeliveryTypeEnum.isLocal(order.getDeliveryType())) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "同城配送订单已核验路线，修改地址请取消后重新下单");
        }
        validateNoActiveShipment(order.getId());
        // 只有待发货状态，才可以修改订单收货地址；
        if (!TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_UPDATE_ADDRESS_FAIL_STATUS_NOT_DELIVERED);
        }

        // 首发暂不自动调整已付款订单的运费；跨地区改址交给运营核对。
        if (DeliveryTypeEnum.EXPRESS.getType().equals(order.getDeliveryType())
                && !Objects.equals(order.getReceiverAreaId(), reqVO.getReceiverAreaId())) {
            throw exception(ORDER_UPDATE_ADDRESS_AREA_CHANGED);
        }
        tradeOrderMapper.updateById(TradeOrderConvert.INSTANCE.convert(reqVO));

        // 记录订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus());
    }

    @Override
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_PICK_UP_RECEIVE)
    public void pickUpOrderByAdmin(Long userId, Long id) {
        getSelf().pickUpOrder(userId, tradeOrderMapper.selectById(id));
    }

    @Override
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_PICK_UP_RECEIVE)
    public void pickUpOrderByAdmin(Long userId, String pickUpVerifyCode) {
        getSelf().pickUpOrder(userId, tradeOrderMapper.selectOneByPickUpVerifyCode(pickUpVerifyCode));
    }

    @Override
    public TradeOrderDO getByPickUpVerifyCode(String pickUpVerifyCode) {
        return tradeOrderMapper.selectOneByPickUpVerifyCode(pickUpVerifyCode);
    }

    @Transactional(rollbackFor = Exception.class)
    public void pickUpOrder(Long userId, TradeOrderDO order) {
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (ObjUtil.notEqual(DeliveryTypeEnum.PICK_UP.getType(), order.getDeliveryType())) {
            throw exception(ORDER_RECEIVE_FAIL_DELIVERY_TYPE_NOT_PICK_UP);
        }
        if (!TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_PICK_UP_FAIL_STATUS_NOT_UNDELIVERED);
        }
        // 情况一：如果是拼团订单，则校验拼团是否成功
        if (TradeOrderTypeEnum.isCombination(order.getType())) {
            CombinationRecordRespDTO combinationRecord = combinationRecordApi.getCombinationRecordByOrderId(
                    order.getUserId(), order.getId());
            if (!CombinationRecordStatusEnum.isSuccess(combinationRecord.getStatus())) {
                throw exception(ORDER_PICK_UP_FAIL_COMBINATION_NOT_SUCCESS);
            }
        }
        DeliveryPickUpStoreDO deliveryPickUpStore = pickUpStoreService.getDeliveryPickUpStore(order.getPickUpStoreId());
        if (deliveryPickUpStore == null
                || !CollUtil.contains(deliveryPickUpStore.getVerifyUserIds(), userId)) {
            throw exception(ORDER_PICK_UP_FAIL_NOT_VERIFY_USER);
        }

        receiveOrder0(order);
    }

    // =================== Order Item ===================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateOrderItemWhenAfterSaleCreate(Long id, Long afterSaleId) {
        TradeOrderItemDO item = tradeOrderItemMapper.selectById(id);
        if (item != null) {
            // 与发货回写串行，保留先发生的售后申请。
            tradeOrderMapper.selectByIdForUpdate(item.getOrderId());
        }
        // 更新订单项
        updateOrderItemAfterSaleStatus(id, TradeOrderItemAfterSaleStatusEnum.NONE.getStatus(),
                TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus(), afterSaleId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateOrderItemWhenAfterSaleSuccess(Long id, Integer refundPrice) {
        // 保留售后来源，状态更新可能清除订单项的关联。
        TradeOrderItemDO orderItem = tradeOrderItemMapper.selectById(id);
        if (orderItem == null) {
            throw exception(ORDER_ITEM_NOT_FOUND);
        }
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(orderItem.getOrderId());
        updateOrderItemAfterSaleStatus(id, TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus(),
                TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus(), null);
        orderItem.setAfterSaleStatus(TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus());
        tradeOrderHandlers.forEach(handler -> handler.afterCancelOrderItem(order, orderItem));

        // 2.1 更新订单的退款金额、积分
        Integer orderRefundPrice = order.getRefundPrice() + refundPrice;
        Integer orderRefundPoint = order.getRefundPoint() + orderItem.getUsePoint();
        Integer refundStatus = isAllOrderItemAfterSaleSuccess(order.getId()) ?
                TradeOrderRefundStatusEnum.ALL.getStatus() // 如果都售后成功，则需要取消订单
                : TradeOrderRefundStatusEnum.PART.getStatus();
        tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId())
                .setRefundStatus(refundStatus)
                .setRefundPrice(orderRefundPrice).setRefundPoint(orderRefundPoint));
        // 2.2 如果全部退款，则进行取消订单
        // 金额已退完不一定所有商品都已退，赠品或零元行仍需履约。
        if (TradeOrderRefundStatusEnum.ALL.getStatus().equals(refundStatus)) {
            getSelf().cancelOrderByAfterSale(order, orderRefundPrice);
        } else {
            refreshCommentCompletion(order);
        }
    }

    @Override
    public void updateOrderItemWhenAfterSaleCancel(Long id) {
        // 更新订单项
        updateOrderItemAfterSaleStatus(id, TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus(),
                TradeOrderItemAfterSaleStatusEnum.NONE.getStatus(), null);
    }

    private void updateOrderItemAfterSaleStatus(Long id, Integer oldAfterSaleStatus, Integer newAfterSaleStatus,
                                                Long afterSaleId) {
        // 更新订单项
        int updateCount = tradeOrderItemMapper.updateAfterSaleStatus(id, oldAfterSaleStatus, newAfterSaleStatus, afterSaleId);
        if (updateCount <= 0) {
            throw exception(ORDER_ITEM_UPDATE_AFTER_SALE_STATUS_FAIL);
        }

    }

    /**
     * 判断指定订单的所有订单项，是不是都售后成功
     *
     * @param id 订单编号
     * @return 是否都售后成功
     */
    private boolean isAllOrderItemAfterSaleSuccess(Long id) {
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderIdForUpdate(id);
        return orderItems.stream().allMatch(orderItem -> Objects.equals(orderItem.getAfterSaleStatus(),
                TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_COMMENT)
    public Long createOrderItemCommentByMember(Long userId, AppTradeOrderItemCommentCreateReqVO createReqVO) {
        TradeOrderItemDO initial = tradeOrderItemMapper.selectByIdAndUserId(createReqVO.getOrderItemId(), userId);
        if (initial == null) {
            throw exception(ORDER_ITEM_NOT_FOUND);
        }
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(initial.getOrderId());
        if (order == null || !Objects.equals(order.getUserId(), userId)) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (!TradeOrderStatusEnum.isCompleted(order.getStatus())) {
            throw exception(ORDER_COMMENT_FAIL_STATUS_NOT_COMPLETED);
        }
        List<TradeOrderItemDO> items = tradeOrderItemMapper.selectListByOrderIdForUpdate(order.getId());
        TradeOrderItemDO item = items.stream().filter(i -> Objects.equals(i.getId(), initial.getId()))
                .findFirst().orElseThrow(() -> exception(ORDER_ITEM_NOT_FOUND));
        if (!isFulfilledItem(item)) {
            throw exception(ORDER_COMMENT_ITEM_INELIGIBLE);
        }
        if (!Boolean.FALSE.equals(order.getCommentStatus()) || !Boolean.FALSE.equals(item.getCommentStatus())) {
            throw exception(ORDER_COMMENT_STATUS_NOT_FALSE);
        }
        Long commentId = createOrderItemComment0(item, createReqVO);
        item.setCommentStatus(true);
        if (finishCommentsIfReady(order, items)) {
            TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus());
        }
        return commentId;
    }

    private static boolean isFulfilledItem(TradeOrderItemDO item) {
        return !Boolean.TRUE.equals(item.getDeliveryExcluded())
                && TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus());
    }

    private static boolean isUnresolvedAfterSale(TradeOrderItemDO item) {
        return !TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus())
                && !TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus().equals(item.getAfterSaleStatus());
    }

    // 在已持有订单锁的售后成功事务内调用；撤销和拒绝会恢复待评资格，处理中不提前关闭待办。
    private void refreshCommentCompletion(TradeOrderDO order) {
        if (TradeOrderStatusEnum.isCompleted(order.getStatus()) && Boolean.FALSE.equals(order.getCommentStatus())) {
            finishCommentsIfReady(order, tradeOrderItemMapper.selectListByOrderIdForUpdate(order.getId()));
        }
    }

    private boolean finishCommentsIfReady(TradeOrderDO order, List<TradeOrderItemDO> items) {
        if (items.stream().noneMatch(TradeOrderUpdateServiceImpl::isFulfilledItem)
                || items.stream().anyMatch(i -> !Boolean.TRUE.equals(i.getDeliveryExcluded())
                && !Boolean.TRUE.equals(i.getCommentStatus()) && (isFulfilledItem(i) || isUnresolvedAfterSale(i)))) {
            return false;
        }
        return tradeOrderMapper.updateByIdAndStatus(order.getId(), TradeOrderStatusEnum.COMPLETED.getStatus(),
                new TradeOrderDO().setCommentStatus(true).setFinishTime(LocalDateTime.now())) > 0;
    }

    @Override
    public int createOrderItemCommentBySystem() {
        // 兼容既有 Quartz 作业，但不以买家名义生成评分，也不把未评价伪装为已评价。
        return 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateOrderCombinationInfo(Long orderId, Long activityId, Long combinationRecordId, Long headId) {
        tradeOrderMapper.updateById(
                new TradeOrderDO().setId(orderId).setCombinationActivityId(activityId)
                        .setCombinationRecordId(combinationRecordId).setCombinationHeadId(headId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelPaidOrder(Long userId, Long orderId, Integer cancelType) {
        // 1.1 这里校验下 cancelType 只允许拼团关闭；
        if (ObjUtil.notEqual(TradeOrderCancelTypeEnum.COMBINATION_CLOSE.getType(), cancelType)) {
            return;
        }
        // 与发货和并发过期任务串行。相同原因已取消时不再回补库存、发起退款。
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(orderId);
        if (order == null || userId == null || !userId.equals(order.getUserId())) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (!TradeOrderTypeEnum.isCombination(order.getType()) || !Boolean.TRUE.equals(order.getPayStatus())) {
            throw exception(ORDER_CANCEL_PAID_FAIL, "已支付的拼团订单");
        }
        if (TradeOrderStatusEnum.isCanceled(order.getStatus()) && cancelType.equals(order.getCancelType())) {
            return;
        }
        if (!TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_CANCEL_PAID_FAIL, "待发货");
        }
        // 1.4 校验订单是否未退款
        if (ObjUtil.notEqual(TradeOrderRefundStatusEnum.NONE.getStatus(), order.getRefundStatus())) {
            throw exception(ORDER_CANCEL_PAID_FAIL, "未退款");
        }

        // 2.1 取消订单
        cancelOrder0(order, TradeOrderCancelTypeEnum.COMBINATION_CLOSE);
        // 2.2 创建退款单
        payRefundApi.createRefund(new PayRefundCreateReqDTO()
                .setAppKey(tradeOrderProperties.getPayAppKey()).setPayOrderId(order.getPayOrderId())
                .setUserIp(NetUtil.getLocalhostStr()) // 使用本机 IP，因为是服务器发起退款的
                .setUserId(order.getUserId()).setUserType(UserTypeEnum.MEMBER.getValue()) // 用户信息
                .setMerchantOrderId(String.valueOf(order.getId())) // 支付单号
                // 特殊：因为订单支持 AfterSale 单个售后退款，也支持整单退款，所以需要通过 order- 进行下区分
                //      具体可见 AfterSaleController 的 updateAfterSaleRefunded 方法
                .setMerchantRefundId("order-" + order.getId())
                .setReason(TradeOrderCancelTypeEnum.COMBINATION_CLOSE.getName()).setPrice(order.getPayPrice())); // 价格信息
    }

    @Override
    public void updatePaidOrderRefunded(Long id, Long payRefundId) {
        PayRefundRespDTO payRefund = payRefundApi.getRefund(payRefundId);
        if (payRefund == null) {
            throw exception(ORDER_UPDATE_PAID_ORDER_REFUNDED_FAIL_REFUND_NOT_FOUND);
        }
        if (id == null || payRefundId == null || !payRefundId.equals(payRefund.getId())
                || !id.toString().equals(payRefund.getMerchantOrderId())
                || !("order-" + id).equals(payRefund.getMerchantRefundId())) {
            throw exception(AFTER_SALE_REFUND_FAIL_REFUND_ORDER_ID_ERROR);
        }
        // 特殊：因为在 cancelPaidOrder 已经进行订单的取消，所以这里必须退款成功！！！
        if (!PayRefundStatusEnum.isSuccess(payRefund.getStatus())) {
            throw exception(ORDER_UPDATE_PAID_ORDER_REFUNDED_FAIL_REFUND_STATUS_NOT_SUCCESS);
        }
    }

    @Override
    public void updateOrderGiveCouponIds(Long userId, Long orderId, List<Long> giveCouponIds) {
        // 1. 检验订单存在
        TradeOrderDO order = tradeOrderMapper.selectOrderByIdAndUserId(orderId, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }

        // 2. 更新订单赠送的优惠券编号列表
        tradeOrderMapper.updateById(new TradeOrderDO().setId(orderId).setGiveCouponIds(giveCouponIds));
    }

    /**
     * 创建订单项的评论的核心实现
     *
     * @param orderItem   订单项
     * @param createReqVO 评论内容
     * @return 评论编号
     */
    private Long createOrderItemComment0(TradeOrderItemDO orderItem, AppTradeOrderItemCommentCreateReqVO createReqVO) {
        // 1. 创建评价
        ProductCommentCreateReqDTO productCommentCreateReqDTO = TradeOrderConvert.INSTANCE.convert04(createReqVO, orderItem);
        Long commentId = productCommentApi.createComment(productCommentCreateReqDTO);

        // 2. 更新订单项评价状态
        tradeOrderItemMapper.updateById(new TradeOrderItemDO().setId(orderItem.getId()).setCommentStatus(Boolean.TRUE));
        return commentId;
    }

    // =================== 营销相关的操作 ===================

    /**
     * 获得自身的代理对象，解决 AOP 生效问题
     *
     * @return 自己
     */
    private TradeOrderUpdateServiceImpl getSelf() {
        return SpringUtil.getBean(getClass());
    }

}
