package cn.iocoder.yudao.module.trade.enums.delivery;

public enum DeliveryAutoStatusEnum {

    PROCESSING,
    ACCEPTED,
    SHIPPED,
    FAILED,
    UNKNOWN,
    CONFLICT,
    CANCELLED;

    public boolean blocksManualDelivery() {
        return this == PROCESSING || this == ACCEPTED || this == UNKNOWN || this == CONFLICT;
    }

}
