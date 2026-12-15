package cn.iocoder.yudao.module.pay;

import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderCreateReqDTO;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.pay.dal.dataobject.order.PayOrderDO;

import java.util.function.Consumer;

import static cn.iocoder.yudao.framework.test.core.util.RandomUtils.randomPojo;

/** Explicitly model unscoped rows for the pre-storefront payment regression suite. */
public final class LegacyPaymentFixtures {
    private LegacyPaymentFixtures() {}

    @SafeVarargs
    public static <T> T legacyPayment(Class<T> type, Consumer<T>... customize) {
        return randomPojo(type, bean -> {
            if (bean instanceof PayOrderCreateReqDTO request) {
                request.setMallAppId(null).setMallPayAppId(null).setMallChannelId(null)
                        .setMallOrderNotifyUrl(null).setMallRefundNotifyUrl(null);
            } else if (bean instanceof PayOrderDO payment) {
                payment.setMallAppId(null).setMallChannelId(null).setMallRefundNotifyUrl(null);
            } else if (bean instanceof PayRefundCreateReqDTO request) {
                request.setPayOrderId(null);
            }
            for (var consumer : customize) consumer.accept(bean);
        });
    }
}
