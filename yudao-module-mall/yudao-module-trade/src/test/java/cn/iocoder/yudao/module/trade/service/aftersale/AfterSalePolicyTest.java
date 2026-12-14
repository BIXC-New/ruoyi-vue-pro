package cn.iocoder.yudao.module.trade.service.aftersale;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AfterSalePolicyTest {

    @Test
    void onlyFullRowAmountIncludingFreeGoods() {
        assertTrue(AfterSalePolicy.fullAmount(0, 0));
        assertTrue(AfterSalePolicy.fullAmount(1000, 1000));
        assertFalse(AfterSalePolicy.fullAmount(1000, 1));
        assertFalse(AfterSalePolicy.fullAmount(1000, 1001));
        assertFalse(AfterSalePolicy.fullAmount(-1, -1));
        assertFalse(AfterSalePolicy.fullAmount(null, null));
    }

    @Test
    void noStockWithoutPhysicalReturnAfterDispatch() {
        assertEquals(3, AfterSalePolicy.restoreCount(3, true, false, null));
        assertEquals(0, AfterSalePolicy.restoreCount(3, false, false, 3));
    }

    @Test
    void onlyInspectedGoodsMayBeSold() {
        assertEquals(1, AfterSalePolicy.restoreCount(3, false, true, 1));
        assertEquals(0, AfterSalePolicy.restoreCount(3, false, true, null));
        assertEquals(0, AfterSalePolicy.restoreCount(3, false, true, 0));
        assertFalse(AfterSalePolicy.validInspection(3, -1));
        assertFalse(AfterSalePolicy.validInspection(3, 4));
        assertTrue(AfterSalePolicy.validInspection(3, 3));
    }
}
