package cn.iocoder.yudao.module.hrm.controller.admin.employee;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.hrm.controller.admin.employee.vo.contact.HrmEmployeeContactRespVO;
import cn.iocoder.yudao.module.hrm.controller.admin.employee.vo.contact.HrmEmployeeContactSaveReqVO;
import cn.iocoder.yudao.module.hrm.dal.dataobject.employee.info.HrmEmployeeContactDO;
import cn.iocoder.yudao.module.hrm.service.employee.info.HrmEmployeeContactService;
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

@Tag(name = "管理后台 - HRM 员工联系人", description = "提供员工联系人相关接口，负责维护员工及其档案资料。")
@RestController
@RequestMapping("/hrm/employee/contact")
@Validated
public class HrmEmployeeContactController {

    @Resource
    private HrmEmployeeContactService contactService;

    @GetMapping("/list")
    @Operation(summary = "查询员工联系人列表", description = "传入员工编号，查询员工联系人列表；返回符合条件的列表。")
    @Parameter(name = "employeeId", description = "员工编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('hrm:employee:query')")
    public CommonResult<List<HrmEmployeeContactRespVO>> getContactList(
            @RequestParam("employeeId") Long employeeId) {
        List<HrmEmployeeContactDO> contacts = contactService.getContactListByEmployeeId(employeeId);
        return success(BeanUtils.toBean(contacts, HrmEmployeeContactRespVO.class));
    }

    @PostMapping("/create")
    @Operation(summary = "创建员工联系人", description = "提交员工编号、联系人名称、关系，创建员工联系人；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('hrm:employee:update')")
    public CommonResult<Long> createContact(@Valid @RequestBody HrmEmployeeContactSaveReqVO reqVO) {
        return success(contactService.createContact(reqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新员工联系人", description = "提交联系人编号、员工编号、联系人名称、关系，更新员工联系人；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('hrm:employee:update')")
    public CommonResult<Boolean> updateContact(@Valid @RequestBody HrmEmployeeContactSaveReqVO reqVO) {
        contactService.updateContact(reqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除员工联系人", description = "传入编号，删除员工联系人；返回操作结果。")
    @Parameter(name = "id", description = "联系人编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('hrm:employee:delete')")
    public CommonResult<Boolean> deleteContact(@RequestParam("id") Long id) {
        contactService.deleteContact(id);
        return success(true);
    }

}
