package cn.iocoder.yudao.module.mes.controller.admin.cal.team;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.framework.excel.core.util.ExcelUtils;
import cn.iocoder.yudao.module.mes.controller.admin.cal.team.vo.MesCalTeamPageReqVO;
import cn.iocoder.yudao.module.mes.controller.admin.cal.team.vo.MesCalTeamRespVO;
import cn.iocoder.yudao.module.mes.controller.admin.cal.team.vo.MesCalTeamSaveReqVO;
import cn.iocoder.yudao.module.mes.dal.dataobject.cal.team.MesCalTeamDO;
import cn.iocoder.yudao.module.mes.service.cal.team.MesCalTeamService;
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

@Tag(name = "管理后台 - MES 班组", description = "提供班组相关接口，负责维护排班日历和生产班组计划。")
@RestController
@RequestMapping("/mes/cal/team")
@Validated
public class MesCalTeamController {

    @Resource
    private MesCalTeamService teamService;

    @PostMapping("/create")
    @Operation(summary = "创建班组", description = "提交班组编码、班组名称、班组类型，创建班组；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('mes:cal-team:create')")
    public CommonResult<Long> createTeam(@Valid @RequestBody MesCalTeamSaveReqVO createReqVO) {
        return success(teamService.createTeam(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新班组", description = "提交班组编号、班组编码、班组名称、班组类型，更新班组；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('mes:cal-team:update')")
    public CommonResult<Boolean> updateTeam(@Valid @RequestBody MesCalTeamSaveReqVO updateReqVO) {
        teamService.updateTeam(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除班组", description = "传入编号，删除班组；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:cal-team:delete')")
    public CommonResult<Boolean> deleteTeam(@RequestParam("id") Long id) {
        teamService.deleteTeam(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询班组", description = "传入编号，查询班组；返回班组详情。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('mes:cal-team:query')")
    public CommonResult<MesCalTeamRespVO> getTeam(@RequestParam("id") Long id) {
        MesCalTeamDO team = teamService.getTeam(id);
        return success(BeanUtils.toBean(team, MesCalTeamRespVO.class));
    }

    @GetMapping("/page")
    @Operation(summary = "查询班组分页", description = "按班组编码、班组名称、班组类型等筛选条件和分页参数，查询班组分页；返回当前页记录和总条数。")
    @PreAuthorize("@ss.hasPermission('mes:cal-team:query')")
    public CommonResult<PageResult<MesCalTeamRespVO>> getTeamPage(@Valid MesCalTeamPageReqVO pageReqVO) {
        PageResult<MesCalTeamDO> pageResult = teamService.getTeamPage(pageReqVO);
        return success(BeanUtils.toBean(pageResult, MesCalTeamRespVO.class));
    }

    @GetMapping("/list")
    @Operation(summary = "查询班组列表", description = "查询班组列表；返回符合条件的列表。")
    @PreAuthorize("@ss.hasPermission('mes:cal-team:query')")
    public CommonResult<List<MesCalTeamRespVO>> getTeamList() {
        List<MesCalTeamDO> list = teamService.getTeamList();
        return success(BeanUtils.toBean(list, MesCalTeamRespVO.class));
    }

    @GetMapping("/export-excel")
    @Operation(summary = "导出班组 Excel", description = "传入班组编码、班组名称、班组类型，导出班组 Excel；响应为下载文件。")
    @PreAuthorize("@ss.hasPermission('mes:cal-team:export')")
    @ApiAccessLog(operateType = EXPORT)
    public void exportTeamExcel(@Valid MesCalTeamPageReqVO pageReqVO,
                                HttpServletResponse response) throws IOException {
        pageReqVO.setPageSize(PageParam.PAGE_SIZE_NONE);
        List<MesCalTeamDO> list = teamService.getTeamPage(pageReqVO).getList();
        // 导出 Excel
        ExcelUtils.write(response, "班组.xls", "数据", MesCalTeamRespVO.class,
                BeanUtils.toBean(list, MesCalTeamRespVO.class));
    }

}
