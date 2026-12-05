package cn.iocoder.yudao.module.trade.dal.dataobject.delivery;

import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@TableName(value = "trade_delivery_local_provider", autoResultMap = true)
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(exclude = "apiKey")
public class LocalDeliveryProviderConfigDO extends TenantBaseDO {

    /**
     * 配置编号
     */
    private Long id;

    /**
     * 服务商编码，后续与适配器编码匹配
     */
    private String provider;

    /**
     * 服务商显示名称
     */
    private String name;

    /**
     * 是否可供门店选择并用于新订单
     */
    private Boolean enabled;

    /**
     * 服务商 API Key，数据库中加密保存
     */
    @TableField(typeHandler = EncryptTypeHandler.class, updateStrategy = FieldStrategy.NOT_NULL)
    private String apiKey;

}
