package cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Event;

@Data
public class DeliveryAutoLogRespVO {

    private Long id;
    private Long orderId;
    private String orderNo;
    private String provider;

    private Integer deliveryType;

    private List<Event> localEvents;
    private String requestNo;
    private String status;
    private String expressName;
    private BigDecimal quotedPrice;
    private String platformTaskId;
    private String platformOrderId;
    private String logisticsNo;
    private String responseCode;
    private String responseMessage;
    private String platformStatus;
    private String notificationStatus;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
