package cn.iocoder.yudao.module.trade.framework.delivery.core.shipment;

import lombok.Getter;

/**
 * 快递平台调用结果。对于提交类操作，只有平台明确拒绝时才可以重新下单。
 */
@Getter
public class DeliveryShipmentException extends RuntimeException {

    private final String code;
    private final boolean rejected;

    public DeliveryShipmentException(String code, String safeMessage, boolean rejected) {
        super(safeMessage);
        this.code = code;
        this.rejected = rejected;
    }

}
