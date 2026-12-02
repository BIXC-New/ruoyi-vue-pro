package cn.iocoder.yudao.module.trade.framework.delivery.core.shipment;

import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoConfigDO;

import java.math.BigDecimal;
import java.util.List;

public interface DeliveryShipmentClient {

    String getProvider();

    String getProviderName();

    List<Quote> quote(DeliveryAutoConfigDO config, Parcel parcel, List<String> carrierCodes);

    Result place(DeliveryAutoConfigDO config, Parcel parcel, Quote quote, String reference,
                 String callbackUrl, String callbackSalt);

    Result detail(DeliveryAutoConfigDO config, String taskId);

    record Parcel(String receiverName, String receiverMobile, String receiverAddress, String cargo, BigDecimal weight) {
    }

    record Quote(String carrierCode, BigDecimal price, String serviceType, PickupWindow pickupWindow) {
    }

    record PickupWindow(String dayType, String start, String end) {
    }

    record Result(String code, String message, String taskId, String platformOrderId,
                  String logisticsNo, String carrierCode, String platformStatus) {
    }

}
