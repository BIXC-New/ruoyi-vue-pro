package cn.iocoder.yudao.module.trade.service.exception;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClosedPaymentPolicyTest {
    @ParameterizedTest
    @CsvSource({
            "900,900,0,0,,,RETRY_CLOSE",
            "900,900,0,0,,900,REVIEW",
            "900,900,30,0,,900,REVIEW",
            "900,900,30,0,,,RESOLVED",
            "900,900,10,0,,,REFUND",
            "900,900,10,0,0,900,PENDING",
            "900,900,10,0,20,900,REFUND",
            "900,900,10,0,10,900,REVIEW",
            "900,900,20,900,10,900,RESOLVED",
            "900,900,20,300,10,300,REVIEW",
            "900,900,20,900,,,REVIEW",
            "900,900,20,900,10,300,REVIEW",
            "900,900,10,0,20,300,REVIEW",
            "900,900,10,0,99,900,REVIEW",
            "900,901,10,0,,,REVIEW",
            "0,0,10,0,,,REVIEW",
            "900,900,,0,,,REVIEW",
            "900,900,10,,,,REVIEW"
    })
    void decide(Integer order, Integer paid, Integer status, Integer refunded, Integer refundStatus,
                Integer price, ClosedPaymentPolicy.Action expected) {
        assertEquals(expected, ClosedPaymentPolicy.decide(order, paid, status, refunded, refundStatus, price));
    }
}
