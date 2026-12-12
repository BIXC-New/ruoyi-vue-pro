package cn.iocoder.yudao.module.product.controller.admin.source;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.product.controller.admin.source.vo.ProductSourceTaskPageReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuImportRespVO;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO;
import cn.iocoder.yudao.module.product.service.source.ProductSourceTaskService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 第三方商品采集任务")
@RestController
@RequestMapping("/product/source-task")
@RequiredArgsConstructor
@PreAuthorize("@ss.hasPermission('product:source-platform:query') and "
        + "(@ss.hasPermission('product:spu:import') or @ss.hasPermission('product:spu:create'))")
public class ProductSourceTaskController {

    private final ProductSourceTaskService service;

    public record CreateRequest(@NotNull Long platformId,
                                @NotNull @Size(min = 1, max = 30) List<@NotBlank @Size(max = 1024) String> sources) {}

    public record TaskItem(Long id, String batchNo, String source, ProductSourceTaskDO.Status status,
                           int attempts, boolean runnable, String productName, Integer skuCount,
                           String failure, LocalDateTime createTime) {}

    @PostMapping("/create")
    public CommonResult<List<Long>> create(@Valid @RequestBody CreateRequest request) {
        return success(service.create(request.platformId(), request.sources()));
    }

    @GetMapping("/page")
    public CommonResult<PageResult<TaskItem>> page(@Valid ProductSourceTaskPageReqVO query) {
        PageResult<ProductSourceTaskDO> result = service.page(query);
        LocalDateTime now = LocalDateTime.now();
        return success(new PageResult<>(result.getList().stream().map(task -> new TaskItem(
                task.getId(), task.getBatchNo(), task.getSource(), task.getStatus(), task.getAttempts(),
                task.canRun(now), task.getProductName(), task.getSkuCount(), task.getFailure(),
                task.getCreateTime())).toList(), result.getTotal()));
    }

    @PostMapping("/run")
    public CommonResult<Boolean> run(@RequestParam("id") Long id) {
        return success(service.run(id));
    }

    @PostMapping("/preview")
    public CommonResult<ProductSpuImportRespVO> preview(@RequestParam("id") Long id) {
        return success(service.preview(id));
    }
}
