package cn.iocoder.yudao.module.statistics.controller.admin.operation;

import io.swagger.v3.oas.annotations.Parameter;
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

@Tag(name = "管理后台 - 商城经营报表", description = "供管理后台使用，涵盖商城经营报表相关接口。各操作按接口权限和业务条件执行。")
@RestController
@RequestMapping("/statistics/operation-report")
public class OperationReportController {
    private final OperationReportService service;

    public OperationReportController(OperationReportService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    @Operation(summary = "经营汇总与支付、退款趋势", description = "统计选定日期区间的经营概况、趋势及渠道数据。实付与成功退款分别按其实际发生时间归集，金额为分。")
    @PreAuthorize("@ss.hasPermission('statistics:trade:query')")
    @Parameter(name = "startDate", description = "统计起始日期，格式 yyyy-MM-dd", required = true)
    @Parameter(name = "endDate", description = "统计结束日期，格式 yyyy-MM-dd", required = true)
    public CommonResult<Summary> summary(
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return success(service.summary(start, end));
    }

    @GetMapping("/products")
    @Operation(summary = "按 SPU 查看支付与已归属退款", description = "分页查看选定日期区间的商品交易统计，退款按可核对的商品归属统计，不做随意分摊。")
    @PreAuthorize("@ss.hasPermission('statistics:trade:query')")
    @Parameter(name = "startDate", description = "统计起始日期，格式 yyyy-MM-dd", required = true)
    @Parameter(name = "endDate", description = "统计结束日期，格式 yyyy-MM-dd", required = true)
    @Parameter(name = "pageNo", description = "页码，从 1 开始", required = false)
    @Parameter(name = "pageSize", description = "每页记录数", required = false)
    public CommonResult<PageResult<Product>> products(
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(value = "pageNo", defaultValue = "1") int pageNo,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return success(service.products(start, end, pageNo, pageSize));
    }

    @GetMapping("/export")
    @Operation(summary = "导出商品经营明细", description = "按指定日期及筛选条件导出经营报表 Excel；只读统计，不更改订单或退款记录。")
    @PreAuthorize("@ss.hasPermission('statistics:trade:query') and @ss.hasPermission('statistics:trade:export')")
    @Parameter(name = "startDate", description = "统计起始日期，格式 yyyy-MM-dd", required = true)
    @Parameter(name = "endDate", description = "统计结束日期，格式 yyyy-MM-dd", required = true)
    public void export(@RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                       @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
                       HttpServletResponse response) throws IOException {
        ExcelUtils.write(response, "商品经营明细.xlsx", "商品经营明细", Product.class, service.export(start, end));
    }
}
