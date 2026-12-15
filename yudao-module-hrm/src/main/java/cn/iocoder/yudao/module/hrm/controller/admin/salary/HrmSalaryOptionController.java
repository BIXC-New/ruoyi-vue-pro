package cn.iocoder.yudao.module.hrm.controller.admin.salary;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.hrm.controller.admin.salary.vo.option.HrmSalaryOptionRespVO;
import cn.iocoder.yudao.module.hrm.controller.admin.salary.vo.option.HrmSalaryOptionSaveReqVO;
import cn.iocoder.yudao.module.hrm.controller.admin.salary.vo.option.HrmSalaryOptionUpdateEnabledReqVO;
import cn.iocoder.yudao.module.hrm.controller.admin.salary.vo.option.HrmSalaryOptionUpdateVisibleReqVO;
import cn.iocoder.yudao.module.hrm.dal.dataobject.salary.config.HrmSalaryOptionDO;
import cn.iocoder.yudao.module.hrm.service.salary.config.HrmSalaryOptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;

@Tag(name = "管理后台 - HRM 薪资项", description = "提供薪资项相关接口，负责处理薪资配置、核算和工资条。")
@RestController
@RequestMapping("/hrm/salary/option")
@Validated
public class HrmSalaryOptionController {

    @Resource
    private HrmSalaryOptionService salaryOptionService;

    @PostMapping("/create")
    @Operation(summary = "创建薪资项", description = "提交父薪资项编码、薪资项名称、备注，创建薪资项；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:option:create')")
    public CommonResult<Long> createSalaryOption(@Valid @RequestBody HrmSalaryOptionSaveReqVO reqVO) {
        return success(salaryOptionService.createSalaryOption(reqVO));
    }

    @PutMapping("/update-enabled")
    @Operation(summary = "更新薪资项启用状态", description = "提交薪资项编号、是否启用，更新薪资项启用状态；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:option:update')")
    public CommonResult<Boolean> updateSalaryOptionEnabled(
            @Valid @RequestBody HrmSalaryOptionUpdateEnabledReqVO reqVO) {
        salaryOptionService.updateSalaryOptionEnabled(reqVO.getId(), reqVO.getEnabled());
        return success(true);
    }

    @PutMapping("/update-visible")
    @Operation(summary = "更新薪资项显示状态", description = "提交薪资项编号、是否显示，更新薪资项显示状态；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:option:update')")
    public CommonResult<Boolean> updateSalaryOptionVisible(
            @Valid @RequestBody HrmSalaryOptionUpdateVisibleReqVO reqVO) {
        salaryOptionService.updateSalaryOptionVisible(reqVO.getId(), reqVO.getVisible());
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除薪资项", description = "传入编号，删除薪资项；返回操作结果。")
    @Parameter(name = "id", description = "薪资项编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('hrm:salary:option:delete')")
    public CommonResult<Boolean> deleteSalaryOption(@RequestParam("id") Long id) {
        salaryOptionService.deleteSalaryOption(id);
        return success(true);
    }

    @PutMapping("/sync")
    @Operation(summary = "同步标准薪资项", description = "同步标准薪资项；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:option:update')")
    public CommonResult<Boolean> syncSalaryOption() {
        salaryOptionService.syncSalaryOption();
        return success(true);
    }

    @GetMapping("/list")
    @Operation(summary = "查询薪资项列表", description = "查询薪资项列表；返回符合条件的列表。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:option:query')")
    public CommonResult<List<HrmSalaryOptionRespVO>> getSalaryOptionList() {
        List<HrmSalaryOptionDO> list = salaryOptionService.getSalaryOptionList();
        return success(BeanUtils.toBean(list, HrmSalaryOptionRespVO.class));
    }

    @GetMapping("/simple-list")
    @Operation(summary = "查询薪资项精简列表", description = "只包含已启用的薪资项；传入参数 adjustable，返回符合条件的列表。")
    @Parameter(name = "adjustable", description = "是否可调薪", example = "true")
    @PreAuthorize("@ss.hasPermission('hrm:salary:option:query')")
    public CommonResult<List<HrmSalaryOptionRespVO>> getSalaryOptionSimpleList(
            @RequestParam(value = "adjustable", required = false) Boolean adjustable) {
        List<HrmSalaryOptionDO> list = salaryOptionService.getSalaryOptionList(adjustable);
        return success(convertList(list, option -> new HrmSalaryOptionRespVO()
                .setCode(option.getCode()).setParentCode(option.getParentCode())
                .setName(option.getName()).setCalculateEnabled(option.getCalculateEnabled())));
    }

}
