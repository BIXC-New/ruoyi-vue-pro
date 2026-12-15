package cn.iocoder.yudao.module.trade.controller.app.order;

import cn.iocoder.yudao.module.member.framework.age.MemberAgeGuard;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TradePurchaseAgeTest {
    @Test
    void guardCheckoutAndSubmissionButNotProductPricesHistoryOrPaymentCallbacks() {
        var guarded = Arrays.stream(AppTradeOrderController.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(MemberAgeGuard.Purchase.class))
                .map(java.lang.reflect.Method::getName).collect(Collectors.toSet());
        assertEquals(Set.of("settlementOrder", "createOrder"), guarded);
    }
}
