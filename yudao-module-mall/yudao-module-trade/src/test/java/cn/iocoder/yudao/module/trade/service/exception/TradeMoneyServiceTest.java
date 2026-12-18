package cn.iocoder.yudao.module.trade.service.exception;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeMoneyMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class TradeMoneyServiceTest extends BaseMockitoUnitTest {
    @InjectMocks
    private TradeMoneyService service;
    @Mock
    private TradeMoneyMapper mapper;
    @Mock
    private TradePaymentAttemptService attempts;
    @Mock
    private TradeOrderMapper orders;
    @Mock
    private TradeOrderProperties properties;
    @Mock
    private PayRefundApi refunds;
    private MockedStatic<SecurityFrameworkUtils> auth;
    private final PaymentRequest request = new PaymentRequest(1L, 2L, 900, 7L);
    private final ClosedPayment payment = new ClosedPayment().setOrderId(1L).setPaymentId(2L).setUserId(3L)
            .setPaid(900).setOrderPrice(900).setRefunded(0).setPaymentStatus(10).setOwnerId(7L);

    @BeforeEach
    void setup() {
        TenantContextHolder.setTenantId(5L);
        auth = mockStatic(SecurityFrameworkUtils.class);
        auth.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(7L);
        when(properties.getPayAppKey()).thenReturn("mall");
    }

    @AfterEach
    void cleanup() {
        auth.close();
        TenantContextHolder.clear();
    }

    @Test
    void closedPaymentUsesStableRefundNumberAndNoSecondRefundWhenPending() {
        when(orders.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO());
        when(mapper.selectClosedPayments(5L, "mall", List.of(1L))).thenReturn(List.of(payment));
        service.refund(request, "127.0.0.1");
        payment.setRefundStatus(0).setRefundPrice(900);
        assertThrows(ServiceException.class, () -> service.refund(request, "127.0.0.1"));
        verify(refunds).createRefund(argThat(r -> "order-1".equals(r.getMerchantRefundId())
                && Long.valueOf(2L).equals(r.getPayOrderId()) && "1".equals(r.getMerchantOrderId()) && r.getPrice() == 900 && "mall".equals(r.getAppKey())));
        verifyNoMoreInteractions(refunds);
        verify(attempts).audit(eq(1L), any());
        verifyNoMoreInteractions(attempts);
    }

    @Test
    void staleAmountOrAnotherOwnerCannotRefund() {
        when(orders.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO());
        when(mapper.selectClosedPayments(5L, "mall", List.of(1L))).thenReturn(List.of(payment));
        payment.setOwnerId(99L);
        assertThrows(ServiceException.class, () -> service.refund(request, "127.0.0.1"));
        payment.setOwnerId(7L).setPaid(901);
        assertThrows(ServiceException.class, () -> service.refund(request, "127.0.0.1"));
        verifyNoInteractions(refunds, attempts);
    }

    @Test
    void closeCannotTurnIntoRefundWhenPaymentArrives() {
        when(orders.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO());
        when(mapper.selectClosedPayments(5L, "mall", List.of(1L))).thenReturn(List.of(payment));
        payment.setPaymentStatus(0);
        service.retryClose(request);
        payment.setPaymentStatus(10);
        assertThrows(ServiceException.class, () -> service.retryClose(request));
        verify(attempts).close(2L);
        verifyNoInteractions(refunds);
    }

    @Test
    void onlyExplicitFailureOrNotSentAllowsAfterSaleSubmission() {
        RefundTrace trace = new RefundTrace().setSaleId(1L);
        when(mapper.selectRefundTraces(5L, "mall", List.of(1L))).thenReturn(List.of(trace));
        for (String state : List.of("WAITING", "SUCCESS", "REVIEW")) {
            trace.setState(state);
            assertThrows(ServiceException.class, () -> service.validateRefundSubmission(1L));
        }
        trace.setState("FAILURE");
        service.validateRefundSubmission(1L);
        trace.setState("NOT_SENT");
        service.validateRefundSubmission(1L);
        verifyNoInteractions(refunds);
    }
}
