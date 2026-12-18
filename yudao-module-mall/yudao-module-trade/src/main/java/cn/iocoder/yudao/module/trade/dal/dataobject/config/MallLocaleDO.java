package cn.iocoder.yudao.module.trade.dal.dataobject.config;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 商城租户默认语言配置 DO
 */
@Data
@TableName("trade_mall_locale")
public class MallLocaleDO {

    /**
     * 租户编号，主键；单租户部署使用 0 保存全局设置
     */
    @TableId(type = IdType.INPUT)
    private Long tenantId;

    /**
     * 商城默认显示语言的代码，例如 zh-CN
     */
    private String defaultLocale;

}
