package cn.iocoder.yudao.module.mes.controller.admin.wm.transfer;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.framework.excel.core.util.ExcelUtils;
import cn.iocoder.yudao.module.mes.controller.admin.wm.transfer.vo.MesWmTransferPageReqVO;
import cn.iocoder.yudao.module.mes.controller.admin.wm.transfer.vo.MesWmTransferRespVO;
import cn.iocoder.yudao.module.mes.controller.admin.wm.transfer.vo.MesWmTransferSaveReqVO;
import cn.iocoder.yudao.module.mes.dal.dataobject.wm.transfer.MesWmTransferDO;
import cn.iocoder.yudao.module.mes.service.wm.transfer.MesWmTransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

import static cn.iocoder.yudao.framework.apilog.core.enums.OperateTypeEnum.EXPORT;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - MES 转移单", description = "提供转移单相关接口，负责处理仓库单据、库存流转与盘点。")
@RestController
@RequestMapping("/mes/wm/transfer")
@Validated
public class MesWmTransferController {

    @Resource
    private MesWmTransferService transferService;

    @PostMapping("/create")
    @Operation(summary = "创建转移单", description = "提交转移单编号、转移单名称、转移单类型，创建转移单；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:create')")
    public CommonResult<Long> createTransfer(@Valid @RequestBody MesWmTransferSaveReqVO createReqVO) {
        return success(transferService.createTransfer(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "修改转移单", description = "提交编号、转移单编号、转移单名称、转移单类型，修改转移单；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:update')")
    public CommonResult<Boolean> updateTransfer(@Valid @RequestBody MesWmTransferSaveReqVO updateReqVO) {
        transferService.updateTransfer(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除转移单", description = "传入编号，删除转移单；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:delete')")
    public CommonResult<Boolean> deleteTransfer(@RequestParam("id") Long id) {
        transferService.deleteTransfer(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询转移单", description = "传入编号，查询转移单；返回转移单详情。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:query')")
    public CommonResult<MesWmTransferRespVO> getTransfer(@RequestParam("id") Long id) {
        MesWmTransferDO transfer = transferService.getTransfer(id);
        return success(BeanUtils.toBean(transfer, MesWmTransferRespVO.class));
    }

    @GetMapping("/page")
    @Operation(summary = "查询转移单分页", description = "按转移单编号、转移单名称、转移单类型、单据状态等筛选条件和分页参数，查询转移单分页；返回当前页记录和总条数。")
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:query')")
    public CommonResult<PageResult<MesWmTransferRespVO>> getTransferPage(
            @Valid MesWmTransferPageReqVO pageReqVO) {
        PageResult<MesWmTransferDO> pageResult = transferService.getTransferPage(pageReqVO);
        return success(BeanUtils.toBean(pageResult, MesWmTransferRespVO.class));
    }

    @GetMapping("/export-excel")
    @Operation(summary = "导出转移单 Excel", description = "传入转移单编号、转移单名称、转移单类型、单据状态，导出转移单 Excel；响应为下载文件。")
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:export')")
    @ApiAccessLog(operateType = EXPORT)
    public void exportTransferExcel(@Valid MesWmTransferPageReqVO pageReqVO,
                                    HttpServletResponse response) throws IOException {
        pageReqVO.setPageSize(PageParam.PAGE_SIZE_NONE);
        PageResult<MesWmTransferDO> pageResult = transferService.getTransferPage(pageReqVO);
        ExcelUtils.write(response, "转移单.xls", "数据", MesWmTransferRespVO.class,
                BeanUtils.toBean(pageResult.getList(), MesWmTransferRespVO.class));
    }

    @PutMapping("/submit")
    @Operation(summary = "提交转移单", description = "传入编号，提交转移单；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:update')")
    public CommonResult<Boolean> submitTransfer(@RequestParam("id") Long id) {
        transferService.submitTransfer(id);
        return success(true);
    }

    @PutMapping("/confirm")
    @Operation(summary = "确认转移单", description = "传入编号，确认转移单；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:update')")
    public CommonResult<Boolean> confirmTransfer(@RequestParam("id") Long id) {
        transferService.confirmTransfer(id);
        return success(true);
    }

    @PutMapping("/stock")
    @Operation(summary = "执行上架", description = "传入编号，执行上架；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:update')")
    public CommonResult<Boolean> stockTransfer(@RequestParam("id") Long id) {
        transferService.stockTransfer(id);
        return success(true);
    }

    @PutMapping("/finish")
    @Operation(summary = "完成转移单", description = "传入编号，完成转移单；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:finish')")
    public CommonResult<Boolean> finishTransfer(@RequestParam("id") Long id) {
        transferService.finishTransfer(id);
        return success(true);
    }

    @PutMapping("/cancel")
    @Operation(summary = "取消转移单", description = "传入编号，取消转移单；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-transfer:update')")
    public CommonResult<Boolean> cancelTransfer(@RequestParam("id") Long id) {
        transferService.cancelTransfer(id);
        return success(true);
    }

}
