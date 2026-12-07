package cn.iocoder.yudao.module.trade.convert.order;

import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TradeOrderConvertTest {

    @Test
    void preservesOrderTextWhenConverting() {
        TradeOrderDO order = new TradeOrderDO().setNo("ORDER-42").setUserRemark("请留言联系");
        TradeOrderItemDO item = new TradeOrderItemDO().setSpuName("商品历史名称");

        assertEquals("ORDER-42", TradeOrderConvert.INSTANCE.convert(order).getNo());
        assertEquals("请留言联系", TradeOrderConvert.INSTANCE.convert(order).getUserRemark());
        assertEquals("商品历史名称", TradeOrderConvert.INSTANCE.convert03(item).getSpuName());
    }

    @Test
    void preservesLocalizedCouponTextWhenConvertingSettlement() {
        TradePriceCalculateRespBO.Coupon coupon = new TradePriceCalculateRespBO.Coupon()
                .setName("Summer Coupon").setMismatchReason("This coupon is not active yet.");
        TradePriceCalculateRespBO calculation = new TradePriceCalculateRespBO()
                .setCoupons(Collections.singletonList(coupon));

        assertEquals(coupon.getName(),
                TradeOrderConvert.INSTANCE.convert(calculation, null).getCoupons().get(0).getName());
        assertEquals(coupon.getMismatchReason(),
                TradeOrderConvert.INSTANCE.convert(calculation, null).getCoupons().get(0).getMismatchReason());
    }

}
