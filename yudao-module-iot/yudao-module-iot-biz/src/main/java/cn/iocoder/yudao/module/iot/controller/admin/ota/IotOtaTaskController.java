package cn.iocoder.yudao.module.iot.controller.admin.ota;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.iot.controller.admin.ota.vo.task.IotOtaTaskPageReqVO;
import cn.iocoder.yudao.module.iot.controller.admin.ota.vo.task.IotOtaTaskRespVO;
import cn.iocoder.yudao.module.iot.controller.admin.ota.vo.task.IotOtaTaskCreateReqVO;
import cn.iocoder.yudao.module.iot.dal.dataobject.ota.IotOtaTaskDO;
import cn.iocoder.yudao.module.iot.service.ota.IotOtaTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - IoT OTA 升级任务", description = "提供OTA 升级任务相关接口，负责管理固件、升级任务和设备升级进度。")
@RestController
@RequestMapping("/iot/ota/task")
@Validated
public class IotOtaTaskController {

    @Resource
    private IotOtaTaskService otaTaskService;

    @PostMapping("/create")
    @Operation(summary = "创建设备 OTA 升级任务", description = "基于已登记的固件选择目标设备并提交任务配置，返回升级任务编号；创建成功不代表目标设备升级完成。")
    @PreAuthorize(value = "@ss.hasPermission('iot:ota-task:create')")
    public CommonResult<Long> createOtaTask(@Valid @RequestBody IotOtaTaskCreateReqVO createReqVO) {
        return success(otaTaskService.createOtaTask(createReqVO));
    }

    @PostMapping("/cancel")
    @Operation(summary = "取消设备 OTA 升级任务", description = "传入升级任务编号，由升级服务处理取消；返回操作结果，不承诺回滚已完成的设备升级。")
    @Parameter(name = "id", description = "升级任务编号", required = true)
    @PreAuthorize(value = "@ss.hasPermission('iot:ota-task:cancel')")
    public CommonResult<Boolean> cancelOtaTask(@RequestParam("id") Long id) {
        otaTaskService.cancelOtaTask(id);
        return success(true);
    }

    @GetMapping("/page")
    @Operation(summary = "查询 OTA 升级任务分页", description = "按任务名称、固件编号等筛选条件和分页参数，查询 OTA 升级任务分页；返回当前页记录和总条数。")
    @PreAuthorize(value = "@ss.hasPermission('iot:ota-task:query')")
    public CommonResult<PageResult<IotOtaTaskRespVO>> getOtaTaskPage(@Valid IotOtaTaskPageReqVO pageReqVO) {
        PageResult<IotOtaTaskDO> pageResult = otaTaskService.getOtaTaskPage(pageReqVO);
        return success(BeanUtils.toBean(pageResult, IotOtaTaskRespVO.class));
    }

    @GetMapping("/get")
    @Operation(summary = "查询 OTA 升级任务", description = "传入编号，查询 OTA 升级任务；返回OTA 升级任务详情。")
    @Parameter(name = "id", description = "升级任务编号", required = true, example = "1024")
    @PreAuthorize(value = "@ss.hasPermission('iot:ota-task:query')")
    public CommonResult<IotOtaTaskRespVO> getOtaTask(@RequestParam("id") Long id) {
        IotOtaTaskDO upgradeTask = otaTaskService.getOtaTask(id);
        return success(BeanUtils.toBean(upgradeTask, IotOtaTaskRespVO.class));
    }

}
