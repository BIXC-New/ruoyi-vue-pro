package cn.iocoder.yudao.module.product.controller.admin.source.vo;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO.Status;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ProductSourceTaskPageReqVO extends PageParam {
    @NotNull
    private Long platformId;
    private Status status;
    private String batchNo;
}
