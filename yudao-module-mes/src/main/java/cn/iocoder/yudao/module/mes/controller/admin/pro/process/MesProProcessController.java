package cn.iocoder.yudao.module.mes.controller.admin.pro.process;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.framework.excel.core.util.ExcelUtils;
import cn.iocoder.yudao.module.mes.controller.admin.pro.process.vo.MesProProcessPageReqVO;
import cn.iocoder.yudao.module.mes.controller.admin.pro.process.vo.MesProProcessRespVO;
import cn.iocoder.yudao.module.mes.controller.admin.pro.process.vo.MesProProcessSaveReqVO;
import cn.iocoder.yudao.module.mes.dal.dataobject.pro.process.MesProProcessDO;
import cn.iocoder.yudao.module.mes.service.pro.process.MesProProcessService;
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
import java.util.List;

import static cn.iocoder.yudao.framework.apilog.core.enums.OperateTypeEnum.EXPORT;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;

@Tag(name = "管理后台 - MES 生产工序", description = "提供生产工序相关接口，负责管理生产工序、工单与现场执行记录。")
@RestController
@RequestMapping("/mes/pro/process")
@Validated
public class MesProProcessController {

    @Resource
    private MesProProcessService processService;

    @PostMapping("/create")
    @Operation(summary = "创建生产工序", description = "提交工序编码、工序名称、工艺要求，创建生产工序；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('mes:pro-process:create')")
    public CommonResult<Long> createProcess(@Valid @RequestBody MesProProcessSaveReqVO createReqVO) {
        return success(processService.createProcess(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新生产工序", description = "提交编号、工序编码、工序名称、工艺要求，更新生产工序；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('mes:pro-process:update')")
    public CommonResult<Boolean> updateProcess(@Valid @RequestBody MesProProcessSaveReqVO updateReqVO) {
        processService.updateProcess(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除生产工序", description = "传入编号，删除生产工序；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:pro-process:delete')")
    public CommonResult<Boolean> deleteProcess(@RequestParam("id") Long id) {
        processService.deleteProcess(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询生产工序", description = "传入编号，查询生产工序；返回生产工序详情。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('mes:pro-process:query')")
    public CommonResult<MesProProcessRespVO> getProcess(@RequestParam("id") Long id) {
        MesProProcessDO process = processService.getProcess(id);
        return success(BeanUtils.toBean(process, MesProProcessRespVO.class));
    }

    @GetMapping("/page")
    @Operation(summary = "查询生产工序分页", description = "按工序编码、工序名称、状态、创建时间等筛选条件和分页参数，查询生产工序分页；返回当前页记录和总条数。")
    @PreAuthorize("@ss.hasPermission('mes:pro-process:query')")
    public CommonResult<PageResult<MesProProcessRespVO>> getProcessPage(@Valid MesProProcessPageReqVO pageReqVO) {
        PageResult<MesProProcessDO> pageResult = processService.getProcessPage(pageReqVO);
        return success(BeanUtils.toBean(pageResult, MesProProcessRespVO.class));
    }

    @GetMapping("/simple-list")
    @Operation(summary = "查询生产工序精简列表", description = "只包含被开启的工序，主要用于前端的下拉选项；返回符合条件的列表。")
    public CommonResult<List<MesProProcessRespVO>> getProcessSimpleList() {
        List<MesProProcessDO> list = processService.getProcessListByStatus(CommonStatusEnum.ENABLE.getStatus());
        return success(convertList(list, process -> new MesProProcessRespVO()
                .setId(process.getId()).setName(process.getName()).setCode(process.getCode())
                .setAttention(process.getAttention()).setRemark(process.getRemark())));
    }

    @GetMapping("/export-excel")
    @Operation(summary = "导出生产工序 Excel", description = "传入工序编码、工序名称、状态、创建时间，导出生产工序 Excel；响应为下载文件。")
    @PreAuthorize("@ss.hasPermission('mes:pro-process:export')")
    @ApiAccessLog(operateType = EXPORT)
    public void exportProcessExcel(@Valid MesProProcessPageReqVO pageReqVO,
                                   HttpServletResponse response) throws IOException {
        pageReqVO.setPageSize(PageParam.PAGE_SIZE_NONE);
        List<MesProProcessDO> list = processService.getProcessPage(pageReqVO).getList();
        List<MesProProcessRespVO> data = BeanUtils.toBean(list, MesProProcessRespVO.class);
        ExcelUtils.write(response, "生产工序.xls", "数据", MesProProcessRespVO.class, data);
    }

}
