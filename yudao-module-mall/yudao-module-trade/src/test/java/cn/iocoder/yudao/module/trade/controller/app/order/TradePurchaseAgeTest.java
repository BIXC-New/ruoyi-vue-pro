package cn.iocoder.yudao.module.trade.controller.app.order;

import cn.iocoder.yudao.module.member.framework.age.MemberAgeGuard;
import cn.iocoder.yudao.module.trade.service.price.calculator.TradeDiscountActivityPriceCalculator;
import jakarta.annotation.security.PermitAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TradePurchaseAgeTest {
    @Test
    void guestPricesDoNotRequireMemberLookup() throws NoSuchMethodException {
        assertNull(new TradeDiscountActivityPriceCalculator().getMemberLevel(null));
        assertTrue(AppTradeOrderController.class.getDeclaredMethod("settlementProduct", List.class)
                .isAnnotationPresent(PermitAll.class));
    }

    @Test
    void guardCheckoutAndSubmissionButNotProductPricesHistoryOrPaymentCallbacks() {
        var guarded = Arrays.stream(AppTradeOrderController.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(MemberAgeGuard.Purchase.class))
                .map(java.lang.reflect.Method::getName).collect(Collectors.toSet());
        assertEquals(Set.of("settlementOrder", "createOrder"), guarded);
    }
}
