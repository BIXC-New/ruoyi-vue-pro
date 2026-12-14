package cn.iocoder.yudao.module.trade.service.aftersale;

/** 退款金额和实际可售件数是不同口径。 */
public final class AfterSalePolicy {

    private AfterSalePolicy() {}

    static boolean fullAmount(Integer paid, Integer requested) {
        return paid != null && paid >= 0 && paid.equals(requested);
    }

    static boolean validInspection(Integer ordered, Integer qualified) {
        return ordered != null && qualified != null && qualified >= 0 && qualified <= ordered;
    }

    public static int restoreCount(int ordered, boolean undelivered,
                                   boolean returned, Integer qualified) {
        if (undelivered) {
            return ordered;
        }
        return returned && validInspection(ordered, qualified) ? qualified : 0;
    }
}
