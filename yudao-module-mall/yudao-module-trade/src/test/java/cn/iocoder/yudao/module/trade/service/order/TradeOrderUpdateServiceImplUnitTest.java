package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.module.trade.service.message.TradeMessageService;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderSettlementReqVO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeCheckoutClaimMapper;
import cn.iocoder.yudao.module.pay.api.order.PayOrderApi;
import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderRespDTO;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundRespDTO;
import cn.iocoder.yudao.module.pay.enums.order.PayOrderStatusEnum;
import cn.iocoder.yudao.module.pay.enums.refund.PayRefundStatusEnum;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderCancelTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderTypeEnum;
import cn.iocoder.yudao.module.trade.framework.order.core.utils.TradeOrderLogUtils;
import cn.iocoder.yudao.module.trade.service.order.handler.TradeOrderHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * {@link TradeOrderUpdateServiceImpl} 的单元测试类
 *
 * 重点覆盖 {@link TradeOrderUpdateServiceImpl#updateOrderPaid(Long, Long)}：回调传入的支付单编号，
 * 必须等于订单绑定的支付单编号，避免其它支付应用中，相同商户订单编号、金额的支付单被用于串单
 *
 * @author 芋道源码
 */
public class TradeOrderUpdateServiceImplUnitTest extends BaseMockitoUnitTest {

    private static final long ORDER_ID = 1L;
    private static final long ORDER_USER_ID = 10L;
    private static final long ORDER_ITEM_ID = 50L;
    /**
     * 订单绑定的支付单编号
     */
    private static final long PAY_ORDER_ID = 100L;
    /**
     * 其它支付单编号，例如说其它支付应用中，相同商户订单编号、金额的支付单
     */
    private static final long OTHER_PAY_ORDER_ID = 200L;
    private static final int ORDER_PAY_PRICE = 500;
    private static final String PAY_CHANNEL_CODE = "wx_lite";

    @InjectMocks
    private TradeOrderUpdateServiceImpl tradeOrderUpdateService;

    @Mock
    private TradeMessageService tradeMessageService;

    @Mock
    private TradeOrderMapper tradeOrderMapper;
    @Mock
    private TradeOrderItemMapper tradeOrderItemMapper;
    @Mock
    private TradeOrderHandler tradeOrderHandler;
    @Mock
    private PayOrderApi payOrderApi;
    @Mock
    private PayRefundApi payRefundApi;
    @Mock
    private TradeCheckoutClaimMapper checkoutClaims;

    private MockedStatic<TradeOrderLogUtils> tradeOrderLogUtilsMockedStatic;

    @BeforeEach
    public void setUp() {
        ReflectionTestUtils.setField(tradeOrderUpdateService, "tradeOrderHandlers",
                Collections.singletonList(tradeOrderHandler));
        // mock 订单操作日志的上下文，用于断言是否记录日志
        tradeOrderLogUtilsMockedStatic = mockStatic(TradeOrderLogUtils.class);
    }

    @AfterEach
    public void tearDown() {
        tradeOrderLogUtilsMockedStatic.close();
    }

    @Test
    public void checkoutReplaysCommittedIdentifiersBeforeConsultingCartOrPayments() {
        var req = checkoutRequest();
        String key = req.getClientRequestId();
        String fingerprint = TradeCheckoutIntent.fingerprint(req);
        when(checkoutClaims.lock(5L, ORDER_USER_ID, key)).thenReturn(new TradeCheckoutClaimMapper.Claim()
                .setFingerprint(fingerprint).setOrderId(ORDER_ID).setPayOrderId(PAY_ORDER_ID));
        TenantContextHolder.setTenantId(5L);
        try {
            TradeOrderDO result = tradeOrderUpdateService.createOrder(ORDER_USER_ID, req);
            org.junit.jupiter.api.Assertions.assertEquals(ORDER_ID, result.getId());
            org.junit.jupiter.api.Assertions.assertEquals(PAY_ORDER_ID, result.getPayOrderId());
            req.setAddressId(9L);
            assertServiceException(() -> tradeOrderUpdateService.createOrder(ORDER_USER_ID, req),
                    ORDER_CREATE_REQUEST_CONFLICT);
            req.setClientRequestId(null);
            assertServiceException(() -> tradeOrderUpdateService.createOrder(ORDER_USER_ID, req),
                    ORDER_CREATE_REQUEST_ID_INVALID);
        } finally {
            TenantContextHolder.clear();
        }
        verify(checkoutClaims).claim(5L, ORDER_USER_ID, key, fingerprint);
        verify(checkoutClaims, never()).complete(anyLong(), anyLong(), anyString(), anyLong(), any());
        verifyNoInteractions(tradeOrderMapper, tradeOrderItemMapper, tradeOrderHandler, payOrderApi);
    }

    @Test
    public void checkoutIntentIgnoresEstimateButPreservesPurchaseDimensions() {
        var request = checkoutRequest();
        String fingerprint = TradeCheckoutIntent.fingerprint(request);
        request.setExpectedLocalDeliveryFee(100);
        org.junit.jupiter.api.Assertions.assertEquals(fingerprint, TradeCheckoutIntent.fingerprint(request));
        request.setCouponId(5L);
        org.junit.jupiter.api.Assertions.assertNotEquals(fingerprint, TradeCheckoutIntent.fingerprint(request));
        request.setCouponId(null);
        request.getItems().get(0).setCartId(8L);
        org.junit.jupiter.api.Assertions.assertNotEquals(fingerprint, TradeCheckoutIntent.fingerprint(request));
    }

    private static AppTradeOrderCreateReqVO checkoutRequest() {
        var request = new AppTradeOrderCreateReqVO().setClientRequestId("0a38f117-514b-4b46-bc71-e89ece1c265d");
        request.setDeliveryType(1).setPointStatus(false).setItems(List.of(
                new AppTradeOrderSettlementReqVO.Item().setCartId(7L)));
        return request;
    }

    @ParameterizedTest
    @NullSource // 绑定的支付单编号尚未回写
    @ValueSource(longs = PAY_ORDER_ID) // 绑定的是其它支付单
    public void testUpdateOrderPaid_unpaidBindingMismatch(Long boundPayOrderId) {
        // mock 数据：未支付的订单
        mockOrder(TradeOrderStatusEnum.UNPAID, false, boundPayOrderId);

        // 调用，并断言异常：在查询支付单前失败
        assertServiceException(() -> tradeOrderUpdateService.updateOrderPaid(ORDER_ID, OTHER_PAY_ORDER_ID),
                ORDER_UPDATE_PAID_FAIL_PAY_ORDER_ID_ERROR);
        assertNoSideEffect();
    }

    @Test
    public void testUpdateOrderPaid_success() {
        // mock 数据：未支付的订单，绑定的支付单与回调一致
        TradeOrderDO order = mockOrder(TradeOrderStatusEnum.UNPAID, false, PAY_ORDER_ID);
        List<TradeOrderItemDO> orderItems = Collections.singletonList(new TradeOrderItemDO().setId(ORDER_ITEM_ID));
        // mock 方法
        when(payOrderApi.getOrder(PAY_ORDER_ID)).thenReturn(buildPayOrder());
        when(tradeOrderMapper.updateByIdAndStatus(eq(ORDER_ID), eq(TradeOrderStatusEnum.UNPAID.getStatus()),
                argThat(update -> Objects.equals(update.getStatus(), TradeOrderStatusEnum.UNDELIVERED.getStatus())
                        && Boolean.TRUE.equals(update.getPayStatus()) && update.getPayTime() != null
                        && Objects.equals(update.getPayChannelCode(), PAY_CHANNEL_CODE)))).thenReturn(1);
        when(tradeOrderItemMapper.selectListByOrderId(ORDER_ID)).thenReturn(orderItems);

        // 调用
        tradeOrderUpdateService.updateOrderPaid(ORDER_ID, PAY_ORDER_ID);
        // 断言：执行后置处理；记录订单日志
        verify(tradeOrderHandler).afterPayOrder(order, orderItems);
        tradeOrderLogUtilsMockedStatic.verify(() -> TradeOrderLogUtils.setOrderInfo(ORDER_ID,
                TradeOrderStatusEnum.UNPAID.getStatus(), TradeOrderStatusEnum.UNDELIVERED.getStatus()));
        tradeOrderLogUtilsMockedStatic.verify(() -> TradeOrderLogUtils.setUserInfo(ORDER_USER_ID,
                UserTypeEnum.MEMBER.getValue()));
    }

    @Test
    public void testUpdateOrderPaid_paidDuplicate() {
        // mock 数据：已支付的订单
        mockOrder(TradeOrderStatusEnum.UNDELIVERED, true, PAY_ORDER_ID);

        // 调用：重复回调，直接返回
        tradeOrderUpdateService.updateOrderPaid(ORDER_ID, PAY_ORDER_ID);
        // 断言
        assertNoSideEffect();
    }

    @Test
    public void testUpdateOrderPaid_paidBindingMismatch() {
        // mock 数据：已支付的订单
        mockOrder(TradeOrderStatusEnum.UNDELIVERED, true, PAY_ORDER_ID);

        // 调用，并断言异常
        assertServiceException(() -> tradeOrderUpdateService.updateOrderPaid(ORDER_ID, OTHER_PAY_ORDER_ID),
                ORDER_UPDATE_PAID_FAIL_PAY_ORDER_ID_ERROR);
        assertNoSideEffect();
    }

    @Test
    public void testUpdateOrderPaid_afterCancelDoesNotFulfill() {
        mockOrder(TradeOrderStatusEnum.CANCELED, false, PAY_ORDER_ID);
        when(payOrderApi.getOrder(PAY_ORDER_ID)).thenReturn(buildPayOrder());

        assertServiceException(() -> tradeOrderUpdateService.updateOrderPaid(ORDER_ID, PAY_ORDER_ID),
                ORDER_UPDATE_PAID_STATUS_NOT_UNPAID);

        verify(tradeOrderMapper).selectById(ORDER_ID);
        verifyNoMoreInteractions(tradeOrderMapper);
        verifyNoInteractions(tradeOrderItemMapper, tradeOrderHandler);
        tradeOrderLogUtilsMockedStatic.verifyNoInteractions();
    }

    @Test
    public void testCombinationCancellationReplayDoesNotRepeatHandlers() {
        Integer reason = TradeOrderCancelTypeEnum.COMBINATION_CLOSE.getType();
        TradeOrderDO order = new TradeOrderDO().setId(ORDER_ID).setUserId(ORDER_USER_ID)
                .setType(TradeOrderTypeEnum.COMBINATION.getType()).setPayStatus(true)
                .setStatus(TradeOrderStatusEnum.CANCELED.getStatus()).setCancelType(reason);
        when(tradeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        tradeOrderUpdateService.cancelPaidOrder(ORDER_USER_ID, ORDER_ID, reason);
        verify(tradeOrderMapper).selectByIdForUpdate(ORDER_ID);
        verifyNoMoreInteractions(tradeOrderMapper);
        verifyNoInteractions(payRefundApi, tradeOrderHandler, tradeOrderItemMapper);
        tradeOrderLogUtilsMockedStatic.verifyNoInteractions();
    }

    @Test
    public void testCombinationExpirationDoesNotCancelShippedOrder() {
        TradeOrderDO order = new TradeOrderDO().setId(ORDER_ID).setUserId(ORDER_USER_ID)
                .setType(TradeOrderTypeEnum.COMBINATION.getType()).setPayStatus(true)
                .setStatus(TradeOrderStatusEnum.DELIVERED.getStatus());
        when(tradeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        assertServiceException(() -> tradeOrderUpdateService.cancelPaidOrder(ORDER_USER_ID, ORDER_ID,
                TradeOrderCancelTypeEnum.COMBINATION_CLOSE.getType()), ORDER_CANCEL_PAID_FAIL, "待发货");
        verifyNoInteractions(payRefundApi, tradeOrderHandler, tradeOrderItemMapper);
    }

    @Test
    public void testWholeOrderRefundReceiptMatchesPaymentRecord() {
        PayRefundRespDTO receipt = new PayRefundRespDTO().setId(300L).setMerchantOrderId(String.valueOf(ORDER_ID))
                .setMerchantRefundId("order-" + ORDER_ID).setStatus(PayRefundStatusEnum.SUCCESS.getStatus());
        when(payRefundApi.getRefund(300L)).thenReturn(receipt);
        tradeOrderUpdateService.updatePaidOrderRefunded(ORDER_ID, 300L);
        tradeOrderUpdateService.updatePaidOrderRefunded(ORDER_ID, 300L);
        receipt.setMerchantRefundId("order-" + (ORDER_ID + 1));
        assertServiceException(() -> tradeOrderUpdateService.updatePaidOrderRefunded(ORDER_ID, 300L),
                AFTER_SALE_REFUND_FAIL_REFUND_ORDER_ID_ERROR);
        verifyNoInteractions(tradeOrderHandler, tradeOrderItemMapper, tradeOrderMapper);
    }

    @Test
    public void testCancelOrderByMemberChecksChannelBeforeCancel() {
        TradeOrderDO order = new TradeOrderDO().setId(ORDER_ID).setUserId(ORDER_USER_ID)
                .setStatus(TradeOrderStatusEnum.UNPAID.getStatus()).setPayOrderId(PAY_ORDER_ID);
        when(tradeOrderMapper.selectOrderByIdAndUserId(ORDER_ID, ORDER_USER_ID)).thenReturn(order);
        when(payOrderApi.getOrder(PAY_ORDER_ID, true)).thenReturn(buildPayOrder());

        assertServiceException(() -> tradeOrderUpdateService.cancelOrderByMember(ORDER_USER_ID, ORDER_ID),
                ORDER_CANCEL_FAIL_STATUS_NOT_UNPAID);

        verify(tradeOrderMapper).selectOrderByIdAndUserId(ORDER_ID, ORDER_USER_ID);
        verifyNoMoreInteractions(tradeOrderMapper);
        verifyNoInteractions(tradeOrderItemMapper, tradeOrderHandler);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidPayOrders")
    public void testUpdateOrderPaid_payOrderInvalid(String name, UnaryOperator<PayOrderRespDTO> payOrderModifier,
                                                    ErrorCode errorCode) {
        // mock 数据：未支付的订单，绑定的支付单与回调一致
        mockOrder(TradeOrderStatusEnum.UNPAID, false, PAY_ORDER_ID);
        // mock 方法
        when(payOrderApi.getOrder(PAY_ORDER_ID)).thenReturn(payOrderModifier.apply(buildPayOrder()));

        // 调用，并断言异常：绑定一致时，原有的支付单校验仍然执行
        assertServiceException(() -> tradeOrderUpdateService.updateOrderPaid(ORDER_ID, PAY_ORDER_ID), errorCode);
        verify(tradeOrderMapper).selectById(ORDER_ID);
        verifyNoMoreInteractions(tradeOrderMapper);
        verifyNoInteractions(tradeOrderItemMapper, tradeOrderHandler);
        tradeOrderLogUtilsMockedStatic.verifyNoInteractions();
    }

    private static Stream<Arguments> invalidPayOrders() {
        return Stream.of(
                Arguments.of("支付单不存在", (UnaryOperator<PayOrderRespDTO>) payOrder -> null, ORDER_NOT_FOUND),
                Arguments.of("支付单未支付", (UnaryOperator<PayOrderRespDTO>) payOrder -> payOrder
                        .setStatus(PayOrderStatusEnum.WAITING.getStatus()), ORDER_UPDATE_PAID_FAIL_PAY_ORDER_STATUS_NOT_SUCCESS),
                Arguments.of("支付金额不一致", (UnaryOperator<PayOrderRespDTO>) payOrder -> payOrder
                        .setPrice(ORDER_PAY_PRICE - 1), ORDER_UPDATE_PAID_FAIL_PAY_PRICE_NOT_MATCH),
                Arguments.of("商户订单编号不一致", (UnaryOperator<PayOrderRespDTO>) payOrder -> payOrder
                        .setMerchantOrderId(String.valueOf(ORDER_ID + 1)), ORDER_UPDATE_PAID_FAIL_PAY_ORDER_ID_ERROR));
    }

    private TradeOrderDO mockOrder(TradeOrderStatusEnum status, boolean payStatus, Long payOrderId) {
        TradeOrderDO order = new TradeOrderDO().setId(ORDER_ID).setUserId(ORDER_USER_ID)
                .setStatus(status.getStatus()).setPayStatus(payStatus).setPayOrderId(payOrderId)
                .setPayPrice(ORDER_PAY_PRICE);
        when(tradeOrderMapper.selectById(ORDER_ID)).thenReturn(order);
        return order;
    }

    private static PayOrderRespDTO buildPayOrder() {
        return new PayOrderRespDTO().setId(PAY_ORDER_ID).setStatus(PayOrderStatusEnum.SUCCESS.getStatus())
                .setPrice(ORDER_PAY_PRICE).setMerchantOrderId(String.valueOf(ORDER_ID)).setChannelCode(PAY_CHANNEL_CODE);
    }

    /**
     * 断言：只查询了订单，没有查询支付单、更新订单、执行后置处理或记录日志
     */
    private void assertNoSideEffect() {
        verify(tradeOrderMapper).selectById(ORDER_ID);
        verifyNoMoreInteractions(tradeOrderMapper);
        verifyNoInteractions(payOrderApi, tradeOrderItemMapper, tradeOrderHandler);
        tradeOrderLogUtilsMockedStatic.verifyNoInteractions();
    }

}
