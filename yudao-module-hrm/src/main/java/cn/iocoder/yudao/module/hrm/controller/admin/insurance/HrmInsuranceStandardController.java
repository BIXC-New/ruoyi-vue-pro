package cn.iocoder.yudao.module.hrm.controller.admin.insurance;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.hrm.controller.admin.insurance.vo.standard.HrmInsuranceStandardProjectListReqVO;
import cn.iocoder.yudao.module.hrm.controller.admin.insurance.vo.standard.HrmInsuranceStandardProjectRespVO;
import cn.iocoder.yudao.module.hrm.controller.admin.insurance.vo.standard.HrmInsuranceStandardTypeListReqVO;
import cn.iocoder.yudao.module.hrm.controller.admin.insurance.vo.standard.HrmInsuranceStandardTypeRespVO;
import cn.iocoder.yudao.module.hrm.service.insurance.config.HrmInsuranceStandardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - HRM 标准参保数据", description = "提供标准参保数据相关接口，负责管理员工参保配置和月度社保数据。")
@RestController
@RequestMapping("/hrm/insurance/standard")
@Validated
public class HrmInsuranceStandardController {

    @Resource
    private HrmInsuranceStandardService insuranceStandardService;

    @GetMapping("/type-list")
    @Operation(summary = "查询标准参保类型列表", description = "传入参保地区编号，查询标准参保类型列表；返回符合条件的列表。")
    @PreAuthorize("@ss.hasPermission('hrm:insurance:scheme:query')")
    public CommonResult<List<HrmInsuranceStandardTypeRespVO>> getStandardTypeList(
            @Valid HrmInsuranceStandardTypeListReqVO reqVO) {
        return success(insuranceStandardService.getStandardTypeList(reqVO.getAreaId()));
    }

    @GetMapping("/project-list")
    @Operation(summary = "查询标准参保项目列表", description = "传入参保地区编号、参保方案编码，查询标准参保项目列表；返回符合条件的列表。")
    @PreAuthorize("@ss.hasPermission('hrm:insurance:scheme:query')")
    public CommonResult<List<HrmInsuranceStandardProjectRespVO>> getStandardProjectList(
            @Valid HrmInsuranceStandardProjectListReqVO reqVO) {
        return success(insuranceStandardService.getStandardProjectList(reqVO.getAreaId(), reqVO.getTypeCode()));
    }

}
