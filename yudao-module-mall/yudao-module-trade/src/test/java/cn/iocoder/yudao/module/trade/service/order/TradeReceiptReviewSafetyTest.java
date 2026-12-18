package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.product.api.comment.ProductCommentApi;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.item.AppTradeOrderItemCommentCreateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.framework.order.core.utils.TradeOrderLogUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_COMMENT_ITEM_INELIGIBLE;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_COMMENT_STATUS_NOT_FALSE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeReceiptReviewSafetyTest extends BaseMockitoUnitTest {

    @InjectMocks
    private TradeOrderUpdateServiceImpl service;
    @Mock
    private TradeOrderMapper orders;
    @Mock
    private TradeOrderItemMapper items;
    @Mock
    private TradeOrderProperties properties;
    @Mock
    private ProductCommentApi comments;

    @Test
    void staleCandidateCannotConfirmExpressOrClosedOrder() {
        TradeOrderDO candidate = new TradeOrderDO().setId(1L).setDeliveryType(3).setStatus(20);
        when(orders.selectByIdForUpdate(1L)).thenReturn(
                new TradeOrderDO().setId(1L).setDeliveryType(1).setStatus(20),
                new TradeOrderDO().setId(1L).setDeliveryType(3).setStatus(40));
        assertFalse(service.receiveOrderBySystem(candidate));
        assertFalse(service.receiveOrderBySystem(candidate));
        verify(orders, never()).updateByIdAndStatus(any(), any(), any());
        verifyNoInteractions(items);
    }

    @Test
    void unresolvedLineFreezesEvenExpiredLocalShipment() {
        TradeOrderDO order = new TradeOrderDO().setId(1L).setDeliveryType(3).setStatus(20)
                .setDeliveryTime(LocalDateTime.now().minusDays(10));
        when(orders.selectByIdForUpdate(1L)).thenReturn(order);
        when(properties.getReceiveExpireTime()).thenReturn(Duration.ofDays(7));
        when(items.selectListByOrderIdForUpdate(1L)).thenReturn(List.of(line(2L, 0), line(3L, 10)));
        assertFalse(service.receiveOrderBySystem(order));
        verify(orders, never()).updateByIdAndStatus(any(), any(), any());
    }

    @Test
    void schedulerNeverImpersonatesCustomer() {
        assertEquals(0, service.createOrderItemCommentBySystem());
        verifyNoInteractions(orders, items, comments);
    }

    @ParameterizedTest
    @CsvSource({"true,0,false", "false,10,false", "false,20,false", "false,0,true"})
    void rejectIneligibleOrRepeatedReview(boolean excluded, int status, boolean reviewed) {
        TradeOrderItemDO item = line(2L, status).setDeliveryExcluded(excluded).setCommentStatus(reviewed);
        prepare(item, line(3L, 0));
        assertServiceException(() -> service.createOrderItemCommentByMember(9L, request()),
                reviewed ? ORDER_COMMENT_STATUS_NOT_FALSE : ORDER_COMMENT_ITEM_INELIGIBLE);
        verifyNoInteractions(comments);
    }

    @ParameterizedTest
    @CsvSource({"20,true", "10,false", "0,false"})
    void refundedLineDoesNotBlockCompletionButPendingLineKeepsItsRight(int status, boolean finish) {
        prepare(line(2L, 0), line(3L, status).setDeliveryExcluded(status == 20));
        when(comments.createComment(any())).thenReturn(7L);
        try (var ignored = mockStatic(TradeOrderLogUtils.class)) {
            assertEquals(Long.valueOf(7L), service.createOrderItemCommentByMember(9L, request()));
        }
        verify(orders, times(finish ? 1 : 0)).updateByIdAndStatus(eq(1L), eq(30),
                argThat(update -> Boolean.TRUE.equals(update.getCommentStatus())));
    }

    private void prepare(TradeOrderItemDO item, TradeOrderItemDO other) {
        when(items.selectByIdAndUserId(2L, 9L)).thenReturn(item);
        when(orders.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO().setId(1L)
                .setUserId(9L).setStatus(30).setCommentStatus(false));
        when(items.selectListByOrderIdForUpdate(1L)).thenReturn(List.of(item, other));
    }

    private static TradeOrderItemDO line(Long id, int status) {
        return new TradeOrderItemDO().setId(id).setOrderId(1L).setUserId(9L).setCommentStatus(false)
                .setDeliveryExcluded(false).setAfterSaleStatus(status);
    }

    private static AppTradeOrderItemCommentCreateReqVO request() {
        AppTradeOrderItemCommentCreateReqVO request = new AppTradeOrderItemCommentCreateReqVO();
        request.setOrderItemId(2L);
        request.setDescriptionScores(4);
        request.setBenefitScores(4);
        return request;
    }
}
