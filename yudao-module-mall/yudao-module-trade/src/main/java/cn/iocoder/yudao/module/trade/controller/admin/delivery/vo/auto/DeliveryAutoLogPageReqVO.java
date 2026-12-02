package cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryAutoStatusEnum;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class DeliveryAutoLogPageReqVO extends PageParam {

    private Long orderId;
    private String orderNo;
    private String provider;
    private DeliveryAutoStatusEnum status;

}
