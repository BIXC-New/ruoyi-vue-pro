package cn.iocoder.yudao.module.hrm.controller.admin.salary;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.hrm.controller.admin.salary.vo.config.HrmSalaryConfigCreateReqVO;
import cn.iocoder.yudao.module.hrm.controller.admin.salary.vo.config.HrmSalaryConfigRespVO;
import cn.iocoder.yudao.module.hrm.controller.admin.salary.vo.config.HrmSalaryConfigUpdateReqVO;
import cn.iocoder.yudao.module.hrm.dal.dataobject.salary.config.HrmSalaryConfigDO;
import cn.iocoder.yudao.module.hrm.service.salary.config.HrmSalaryConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - HRM 薪资配置", description = "提供薪资配置相关接口，负责处理薪资配置、核算和工资条。")
@RestController
@RequestMapping("/hrm/salary/config")
@Validated
public class HrmSalaryConfigController {

    @Resource
    private HrmSalaryConfigService salaryConfigService;

    @PostMapping("/create")
    @Operation(summary = "创建薪资配置", description = "提交计薪周期开始日、社保对应月份类型、工资开始年份、工资开始月份，创建薪资配置；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:config:update')")
    public CommonResult<Long> createSalaryConfig(@Valid @RequestBody HrmSalaryConfigCreateReqVO reqVO) {
        return success(salaryConfigService.createSalaryConfig(reqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新薪资配置", description = "提交社保对应月份类型，更新薪资配置；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:config:update')")
    public CommonResult<Boolean> updateSalaryConfig(@Valid @RequestBody HrmSalaryConfigUpdateReqVO reqVO) {
        salaryConfigService.updateSalaryConfig(reqVO);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询薪资配置", description = "查询薪资配置；返回薪资配置详情。")
    @PreAuthorize("@ss.hasPermission('hrm:salary:config:query')")
    public CommonResult<HrmSalaryConfigRespVO> getSalaryConfig() {
        HrmSalaryConfigDO config = salaryConfigService.getSalaryConfig();
        return success(BeanUtils.toBean(config, HrmSalaryConfigRespVO.class));
    }

}
