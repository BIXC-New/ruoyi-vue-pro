package cn.iocoder.yudao.module.trade.dal.dataobject.delivery;

import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.List;

@TableName(value = "trade_delivery_auto_config", autoResultMap = true)
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(exclude = {"apiKey", "apiSecret", "customer", "senderMobile", "senderAddress"})
public class DeliveryAutoConfigDO extends TenantBaseDO {

    private Long id;
    private String provider;
    private Boolean enabled;

    /** 自动选择平台时，数字越小越优先 */
    private Integer priority;
    private String senderName;
    private String senderMobile;
    private String senderAddress;
    private String callbackUrl;
    private Long notifyUserId;

    /** 商品缺少重量时使用的整单包裹重量（千克） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal fallbackWeight;

    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<Long> expressIds;

    @TableField(typeHandler = EncryptTypeHandler.class)
    private String apiKey;

    @TableField(typeHandler = EncryptTypeHandler.class)
    private String apiSecret;

    @TableField(typeHandler = EncryptTypeHandler.class)
    private String customer;

}
