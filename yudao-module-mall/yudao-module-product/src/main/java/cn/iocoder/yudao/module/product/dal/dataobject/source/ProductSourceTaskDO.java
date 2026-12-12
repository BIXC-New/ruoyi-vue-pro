package cn.iocoder.yudao.module.product.dal.dataobject.source;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("product_source_task")
public class ProductSourceTaskDO extends TenantBaseDO {

    public enum Status { PENDING, RUNNING, READY, FAILED }

    @TableId
    private Long id;
    private Long platformId;
    private String platformCode;
    private String batchNo;
    private String source;
    private Status status;
    private Integer attempts;
    private LocalDateTime startedAt;
    private String productName;
    private Integer skuCount;
    private String snapshot;
    private String failure;

    public boolean canRun(LocalDateTime now) {
        return status == Status.PENDING || status == Status.FAILED
                || (status == Status.RUNNING && startedAt != null && !startedAt.plusMinutes(5).isAfter(now));
    }
}
