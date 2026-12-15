package cn.iocoder.yudao.module.mes.controller.admin.dv.machinery;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.mes.controller.admin.dv.machinery.vo.type.MesDvMachineryTypeListReqVO;
import cn.iocoder.yudao.module.mes.controller.admin.dv.machinery.vo.type.MesDvMachineryTypeRespVO;
import cn.iocoder.yudao.module.mes.controller.admin.dv.machinery.vo.type.MesDvMachineryTypeSaveReqVO;
import cn.iocoder.yudao.module.mes.dal.dataobject.dv.machinery.MesDvMachineryTypeDO;
import cn.iocoder.yudao.module.mes.service.dv.machinery.MesDvMachineryTypeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;

@Tag(name = "管理后台 - MES 设备类型", description = "提供设备类型相关接口，负责维护设备台账及点检、保养和维修记录。")
@RestController
@RequestMapping("/mes/dv/machinery-type")
@Validated
public class MesDvMachineryTypeController {

    @Resource
    private MesDvMachineryTypeService machineryTypeService;

    @PostMapping("/create")
    @Operation(summary = "创建设备类型", description = "提交类型编码、类型名称、父类型编号，创建设备类型；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('mes:dv-machinery-type:create')")
    public CommonResult<Long> createMachineryType(@Valid @RequestBody MesDvMachineryTypeSaveReqVO createReqVO) {
        return success(machineryTypeService.createMachineryType(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新设备类型", description = "提交编号、类型编码、类型名称、父类型编号，更新设备类型；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('mes:dv-machinery-type:update')")
    public CommonResult<Boolean> updateMachineryType(@Valid @RequestBody MesDvMachineryTypeSaveReqVO updateReqVO) {
        machineryTypeService.updateMachineryType(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除设备类型", description = "传入编号，删除设备类型；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:dv-machinery-type:delete')")
    public CommonResult<Boolean> deleteMachineryType(@RequestParam("id") Long id) {
        machineryTypeService.deleteMachineryType(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询设备类型", description = "传入编号，查询设备类型；返回设备类型详情。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('mes:dv-machinery-type:query')")
    public CommonResult<MesDvMachineryTypeRespVO> getMachineryType(@RequestParam("id") Long id) {
        MesDvMachineryTypeDO machineryType = machineryTypeService.getMachineryType(id);
        return success(BeanUtils.toBean(machineryType, MesDvMachineryTypeRespVO.class));
    }

    @GetMapping("/list")
    @Operation(summary = "查询设备类型列表", description = "传入类型名称、状态，查询设备类型列表；返回符合条件的列表。")
    @PreAuthorize("@ss.hasPermission('mes:dv-machinery-type:query')")
    public CommonResult<List<MesDvMachineryTypeRespVO>> getMachineryTypeList(@Valid MesDvMachineryTypeListReqVO listReqVO) {
        List<MesDvMachineryTypeDO> list = machineryTypeService.getMachineryTypeList(listReqVO);
        return success(BeanUtils.toBean(list, MesDvMachineryTypeRespVO.class));
    }

    @GetMapping("/simple-list")
    @Operation(summary = "查询设备类型精简列表", description = "只包含被开启的类型，主要用于前端的下拉选项；返回符合条件的列表。")
    public CommonResult<List<MesDvMachineryTypeRespVO>> getMachineryTypeSimpleList() {
        List<MesDvMachineryTypeDO> list = machineryTypeService.getMachineryTypeList(
                new MesDvMachineryTypeListReqVO().setStatus(CommonStatusEnum.ENABLE.getStatus()));
        return success(convertList(list, machineryType -> new MesDvMachineryTypeRespVO()
                .setId(machineryType.getId()).setName(machineryType.getName()).setParentId(machineryType.getParentId())
                .setCode(machineryType.getCode()).setRemark(machineryType.getRemark())));
    }

}
