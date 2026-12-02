package cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class DeliveryAutoLogRespVO {

    private Long id;
    private Long orderId;
    private String orderNo;
    private String provider;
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
