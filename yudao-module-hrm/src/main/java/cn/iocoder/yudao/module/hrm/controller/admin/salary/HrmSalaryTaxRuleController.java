package cn.iocoder.yudao.module.hrm.controller.admin.salary;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.hrm.controller.admin.salary.vo.taxrule.HrmSalaryTaxRuleRespVO;
import cn.iocoder.yudao.module.hrm.controller.admin.salary.vo.taxrule.HrmSalaryTaxRuleSaveReqVO;
import cn.iocoder.yudao.module.hrm.dal.dataobject.salary.config.HrmSalaryTaxRuleDO;
import cn.iocoder.yudao.module.hrm.service.salary.config.HrmSalaryGroupService;
import cn.iocoder.yudao.module.hrm.service.salary.config.HrmSalaryTaxRuleService;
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
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;

@Tag(name = "管理后台 - HRM 计税规则", description = "提供计税规则相关接口，负责处理薪资配置、核算和工资条。")
@RestController
@RequestMapping("/hrm/salary/tax-rule")
@Validated
public class HrmSalaryTaxRuleController {

    @Resource
    private HrmSalaryTaxRuleService salaryTaxRuleService;
    @Resource
    private HrmSalaryGroupService salaryGroupService;

    @PostMapping("/create")
    @Operation(summary = "创建计税规则", description = "提交计税规则名称、计税类型、是否计税，创建计税规则；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:tax-rule:create')")
    public CommonResult<Long> createSalaryTaxRule(@Valid @RequestBody HrmSalaryTaxRuleSaveReqVO reqVO) {
        return success(salaryTaxRuleService.createSalaryTaxRule(reqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "修改计税规则", description = "提交计税规则编号、计税规则名称、计税类型、是否计税，修改计税规则；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:tax-rule:update')")
    public CommonResult<Boolean> updateSalaryTaxRule(@Valid @RequestBody HrmSalaryTaxRuleSaveReqVO reqVO) {
        salaryTaxRuleService.updateSalaryTaxRule(reqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除计税规则", description = "传入编号，删除计税规则；返回操作结果。")
    @Parameter(name = "id", description = "计税规则编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('hrm:salary:tax-rule:delete')")
    public CommonResult<Boolean> deleteSalaryTaxRule(@RequestParam("id") Long id) {
        salaryTaxRuleService.deleteSalaryTaxRule(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询计税规则", description = "传入编号，查询计税规则；返回计税规则详情。")
    @Parameter(name = "id", description = "计税规则编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('hrm:salary:tax-rule:query')")
    public CommonResult<HrmSalaryTaxRuleRespVO> getSalaryTaxRule(@RequestParam("id") Long id) {
        HrmSalaryTaxRuleDO taxRule = salaryTaxRuleService.getSalaryTaxRule(id);
        return success(BeanUtils.toBean(taxRule, HrmSalaryTaxRuleRespVO.class));
    }

    @GetMapping("/list")
    @Operation(summary = "查询计税规则列表", description = "查询计税规则列表；返回符合条件的列表。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:tax-rule:query')")
    public CommonResult<List<HrmSalaryTaxRuleRespVO>> getSalaryTaxRuleList() {
        // 1. 获得计税规则及其使用数量
        List<HrmSalaryTaxRuleDO> taxRules = salaryTaxRuleService.getSalaryTaxRuleList();
        Map<Long, Long> usedGroupCountMap = salaryGroupService.getSalaryGroupCountMapByTaxRuleIds(
                convertSet(taxRules, HrmSalaryTaxRuleDO::getId));

        // 2. 拼接响应
        return success(BeanUtils.toBean(taxRules, HrmSalaryTaxRuleRespVO.class,
                rule -> rule.setUsedGroupCount(usedGroupCountMap.getOrDefault(rule.getId(), 0L))));
    }

}
