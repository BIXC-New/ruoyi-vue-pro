package cn.iocoder.yudao.module.trade.dal.dataobject.config;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("trade_mall_locale")
public class MallLocaleDO {

    @TableId(type = IdType.INPUT)
    private Long tenantId;

    private String defaultLocale;

}
