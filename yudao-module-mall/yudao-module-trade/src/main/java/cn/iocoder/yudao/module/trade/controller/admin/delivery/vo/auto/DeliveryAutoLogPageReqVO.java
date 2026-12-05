package cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;

@Data
@EqualsAndHashCode(callSuper = true)
public class DeliveryAutoLogPageReqVO extends PageParam {

    private Long orderId;
    private String orderNo;
    private String provider;

    private Integer deliveryType;

    private String platformOrderId;

    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime[] createTime;
    private DeliveryAutoStatusEnum status;

}
