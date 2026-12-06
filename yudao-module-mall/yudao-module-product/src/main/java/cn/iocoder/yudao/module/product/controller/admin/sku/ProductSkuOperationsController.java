package cn.iocoder.yudao.module.product.controller.admin.sku;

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

@RestController
@RequestMapping("/product/sku")
@Validated
public class ProductSkuOperationsController {
    @Resource
    private ProductSkuOperationsService operations;

    @GetMapping("/low-stock-categories")
    @PreAuthorize("@ss.hasPermission('product:spu:query')")
    public CommonResult<List<CategoryRow>> lowStockCategories() {
        return success(operations.lowStockCategories());
    }

    @GetMapping("/low-stock-page")
    @PreAuthorize("@ss.hasPermission('product:spu:query')")
    public CommonResult<LowStockPage> lowStock(@Valid LowStockQuery query) {
        return success(operations.lowStock(query));
    }

    @GetMapping("/stock-log-page")
    @PreAuthorize("@ss.hasPermission('product:sku:stock-log:query')")
    public CommonResult<StockLogPage> stockLogs(@Valid StockLogQuery query) {
        return success(operations.stockLogs(query));
    }
}
