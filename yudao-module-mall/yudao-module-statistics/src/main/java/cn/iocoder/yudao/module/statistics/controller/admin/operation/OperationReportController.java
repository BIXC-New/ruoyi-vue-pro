package cn.iocoder.yudao.module.statistics.controller.admin.operation;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.excel.core.util.ExcelUtils;
import cn.iocoder.yudao.module.statistics.service.operation.OperationModels.*;
import cn.iocoder.yudao.module.statistics.service.operation.OperationReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.LocalDate;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 商城经营报表")
@RestController
@RequestMapping("/statistics/operation-report")
public class OperationReportController {
    private final OperationReportService service;

    public OperationReportController(OperationReportService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    @Operation(summary = "经营汇总与支付、退款趋势")
    @PreAuthorize("@ss.hasPermission('statistics:trade:query')")
    public CommonResult<Summary> summary(
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return success(service.summary(start, end));
    }

    @GetMapping("/products")
    @Operation(summary = "按 SPU 查看支付与已归属退款")
    @PreAuthorize("@ss.hasPermission('statistics:trade:query')")
    public CommonResult<PageResult<Product>> products(
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(value = "pageNo", defaultValue = "1") int pageNo,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return success(service.products(start, end, pageNo, pageSize));
    }

    @GetMapping("/export")
    @Operation(summary = "导出商品经营明细")
    @PreAuthorize("@ss.hasPermission('statistics:trade:query') and @ss.hasPermission('statistics:trade:export')")
    public void export(@RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                       @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
                       HttpServletResponse response) throws IOException {
        ExcelUtils.write(response, "商品经营明细.xlsx", "商品经营明细", Product.class, service.export(start, end));
    }
}
