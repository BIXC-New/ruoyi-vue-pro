package cn.iocoder.yudao.module.trade.dal.dataobject.delivery;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("trade_delivery_auto_log")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(exclude = "callbackSalt")
public class DeliveryAutoLogDO extends TenantBaseDO {

    private Long id;
    private Long orderId;
    private String orderNo;
    private String provider;

    /**
     * 配送方式，快递寄件为 1，同城配送为 3
     */
    private Integer deliveryType;

    /**
     * 同城配送状态与接口操作的历史记录
     */
    private String localDeliveryHistory;

    /**
     * 同城配送最新服务商进度及骑手信息
     */
    private String localDeliveryProgress;

    /**
     * 同城配送状态同步租约到期时间
     */
    private LocalDateTime localSyncLeaseUntil;
    private String requestNo;
    private String status;
    private Long expressId;
    private String expressCode;
    private String expressName;
    private BigDecimal quotedPrice;
    private String platformTaskId;
    private String platformOrderId;
    private String logisticsNo;
    private String responseCode;
    private String responseMessage;
    private String platformStatus;
    private String callbackSalt;
    private LocalDateTime nextSyncTime;
    private Long notifyUserId;
    private String notificationStatus;

}
