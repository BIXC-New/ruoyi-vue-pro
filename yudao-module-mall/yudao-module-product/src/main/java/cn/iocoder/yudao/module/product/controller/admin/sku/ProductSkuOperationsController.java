package cn.iocoder.yudao.module.product.controller.admin.sku;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuOperationsService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.product.controller.admin.sku.vo.ProductSkuOperationsModels.*;

@Tag(name = "管理后台 - 库存预警与库存流水", description = "查询低库存商品与 SKU 库存变动记录，用于运营排查和补货。")
@RestController
@RequestMapping("/product/sku")
@Validated
public class ProductSkuOperationsController {
    @Resource
    private ProductSkuOperationsService operations;

    @GetMapping("/low-stock-categories")
    @Operation(summary = "列出低库存商品分类", description = "返回库存预警页面可用的商品分类选项，不修改库存。")
    @PreAuthorize("@ss.hasPermission('product:spu:query')")
    public CommonResult<List<CategoryRow>> lowStockCategories() {
        return success(operations.lowStockCategories());
    }

    @GetMapping("/low-stock-page")
    @Operation(summary = "分页查询低库存 SKU", description = "按筛选条件查询低库存 SKU、商品及相关库存概要，不修改库存。")
    @PreAuthorize("@ss.hasPermission('product:spu:query')")
    public CommonResult<LowStockPage> lowStock(@Valid LowStockQuery query) {
        return success(operations.lowStock(query));
    }

    @GetMapping("/stock-log-page")
    @Operation(summary = "分页查询 SKU 库存流水", description = "按 SKU 等条件查询在库数量变更及业务来源，不对库存执行调整。")
    @PreAuthorize("@ss.hasPermission('product:sku:stock-log:query')")
    public CommonResult<StockLogPage> stockLogs(@Valid StockLogQuery query) {
        return success(operations.stockLogs(query));
    }
}
