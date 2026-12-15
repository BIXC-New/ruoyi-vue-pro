package cn.iocoder.yudao.module.hrm.controller.admin.employee;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.hrm.controller.admin.employee.vo.trainingexperience.HrmEmployeeTrainingExperienceRespVO;
import cn.iocoder.yudao.module.hrm.controller.admin.employee.vo.trainingexperience.HrmEmployeeTrainingExperienceSaveReqVO;
import cn.iocoder.yudao.module.hrm.dal.dataobject.employee.experience.HrmEmployeeTrainingExperienceDO;
import cn.iocoder.yudao.module.hrm.service.employee.experience.HrmEmployeeTrainingExperienceService;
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

@Tag(name = "管理后台 - HRM 员工培训经历", description = "提供员工培训经历相关接口，负责维护员工及其档案资料。")
@RestController
@RequestMapping("/hrm/employee/training-experience")
@Validated
public class HrmEmployeeTrainingExperienceController {

    @Resource
    private HrmEmployeeTrainingExperienceService trainingExperienceService;

    @GetMapping("/list")
    @Operation(summary = "查询员工培训经历列表", description = "传入员工编号，查询员工培训经历列表；返回符合条件的列表。")
    @Parameter(name = "employeeId", description = "员工编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('hrm:employee:query')")
    public CommonResult<List<HrmEmployeeTrainingExperienceRespVO>> getTrainingExperienceList(
            @RequestParam("employeeId") Long employeeId) {
        List<HrmEmployeeTrainingExperienceDO> trainingExperiences =
                trainingExperienceService.getTrainingExperienceListByEmployeeId(employeeId);
        return success(BeanUtils.toBean(trainingExperiences, HrmEmployeeTrainingExperienceRespVO.class));
    }

    @PostMapping("/create")
    @Operation(summary = "创建员工培训经历", description = "提交员工编号、培训课程、培训机构名称，创建员工培训经历；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('hrm:employee:update')")
    public CommonResult<Long> createTrainingExperience(
            @Valid @RequestBody HrmEmployeeTrainingExperienceSaveReqVO reqVO) {
        return success(trainingExperienceService.createTrainingExperience(reqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新员工培训经历", description = "提交培训经历编号、员工编号、培训课程、培训机构名称，更新员工培训经历；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('hrm:employee:update')")
    public CommonResult<Boolean> updateTrainingExperience(
            @Valid @RequestBody HrmEmployeeTrainingExperienceSaveReqVO reqVO) {
        trainingExperienceService.updateTrainingExperience(reqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除员工培训经历", description = "传入编号，删除员工培训经历；返回操作结果。")
    @Parameter(name = "id", description = "培训经历编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('hrm:employee:delete')")
    public CommonResult<Boolean> deleteTrainingExperience(@RequestParam("id") Long id) {
        trainingExperienceService.deleteTrainingExperience(id);
        return success(true);
    }

}
