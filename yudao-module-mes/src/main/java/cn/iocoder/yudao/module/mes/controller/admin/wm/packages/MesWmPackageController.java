package cn.iocoder.yudao.module.mes.controller.admin.wm.packages;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.collection.MapUtils;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.mes.controller.admin.wm.packages.vo.MesWmPackagePageReqVO;
import cn.iocoder.yudao.module.mes.controller.admin.wm.packages.vo.MesWmPackageRespVO;
import cn.iocoder.yudao.module.mes.controller.admin.wm.packages.vo.MesWmPackageSaveReqVO;
import cn.iocoder.yudao.module.mes.dal.dataobject.md.client.MesMdClientDO;
import cn.iocoder.yudao.module.mes.dal.dataobject.md.unitmeasure.MesMdUnitMeasureDO;
import cn.iocoder.yudao.module.mes.dal.dataobject.wm.packages.MesWmPackageDO;
import cn.iocoder.yudao.module.mes.service.md.client.MesMdClientService;
import cn.iocoder.yudao.module.mes.service.md.unitmeasure.MesMdUnitMeasureService;
import cn.iocoder.yudao.module.mes.service.wm.packages.MesWmPackageService;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import cn.iocoder.yudao.module.system.api.user.dto.AdminUserRespDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Stream;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSetByFlatMap;

@Tag(name = "管理后台 - MES 装箱单", description = "提供装箱单相关接口，负责处理仓库单据、库存流转与盘点。")
@RestController
@RequestMapping("/mes/wm/package")
@Validated
public class MesWmPackageController {

    @Resource
    private MesWmPackageService packageService;
    @Resource
    private MesMdClientService clientService;
    @Resource
    private MesMdUnitMeasureService unitMeasureService;

    @Resource
    private AdminUserApi adminUserApi;

    @PostMapping("/create")
    @Operation(summary = "创建装箱单", description = "提交装箱单编号、装箱日期、销售订单编号，创建装箱单；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('mes:wm-package:create')")
    public CommonResult<Long> createPackage(@Valid @RequestBody MesWmPackageSaveReqVO createReqVO) {
        return success(packageService.createPackage(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "修改装箱单", description = "提交编号、装箱单编号、装箱日期、销售订单编号，修改装箱单；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('mes:wm-package:update')")
    public CommonResult<Boolean> updatePackage(@Valid @RequestBody MesWmPackageSaveReqVO updateReqVO) {
        packageService.updatePackage(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除装箱单", description = "传入编号，删除装箱单；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-package:delete')")
    public CommonResult<Boolean> deletePackage(@RequestParam("id") Long id) {
        packageService.deletePackage(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询装箱单", description = "传入编号，查询装箱单；返回装箱单详情。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('mes:wm-package:query')")
    public CommonResult<MesWmPackageRespVO> getPackage(@RequestParam("id") Long id) {
        MesWmPackageDO packageDO = packageService.getPackage(id);
        if (packageDO == null) {
            return success(null);
        }
        return success(buildRespVOList(Collections.singletonList(packageDO)).get(0));
    }

    @GetMapping("/page")
    @Operation(summary = "查询装箱单分页", description = "按装箱单编号、销售订单编号、客户 ID、父箱 ID等筛选条件和分页参数，查询装箱单分页；返回当前页记录和总条数。")
    @PreAuthorize("@ss.hasPermission('mes:wm-package:query')")
    public CommonResult<PageResult<MesWmPackageRespVO>> getPackagePage(
            @Valid MesWmPackagePageReqVO pageReqVO) {
        PageResult<MesWmPackageDO> pageResult = packageService.getPackagePage(pageReqVO);
        return success(new PageResult<>(buildRespVOList(pageResult.getList()), pageResult.getTotal()));
    }

    @PutMapping("/finish")
    @Operation(summary = "完成装箱单", description = "传入编号，完成装箱单；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-package:update')")
    public CommonResult<Boolean> finishPackage(@RequestParam("id") Long id) {
        packageService.finishPackage(id);
        return success(true);
    }

    @PutMapping("/add-child-package")
    @Operation(summary = "添加子箱", description = "传入参数 parentId、参数 childId，添加子箱；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('mes:wm-package:update')")
    public CommonResult<Boolean> addChildPackage(@Parameter(description = "父包装编号") @RequestParam("parentId") Long parentId,
            @Parameter(description = "子包装编号") @RequestParam("childId") Long childId) {
        packageService.addChildPackage(parentId, childId);
        return success(true);
    }

    @PutMapping("/remove-child-package")
    @Operation(summary = "移除子箱", description = "传入参数 childId，移除子箱；返回操作结果。")
    @Parameter(name = "childId", description = "子箱编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-package:update')")
    public CommonResult<Boolean> removeChildPackage(@RequestParam("childId") Long childId) {
        packageService.removeChildPackage(childId);
        return success(true);
    }


    // ========== 私有方法 ==========

    private List<MesWmPackageRespVO> buildRespVOList(List<MesWmPackageDO> list) {
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyList();
        }
        // 批量查询客户
        Map<Long, MesMdClientDO> clientMap = clientService.getClientMap(
                convertSet(list, MesWmPackageDO::getClientId));
        // 批量查询计量单位（尺寸 + 重量）
        Map<Long, MesMdUnitMeasureDO> unitMeasureMap = unitMeasureService.getUnitMeasureMap(
                convertSetByFlatMap(list, p -> Stream.of(p.getSizeUnitId(), p.getWeightUnitId())));
        // 批量查询检查员
        Map<Long, AdminUserRespDTO> userMap = adminUserApi.getUserMap(
                convertSet(list, MesWmPackageDO::getInspectorUserId));
        // 构建返回结果
        return BeanUtils.toBean(list, MesWmPackageRespVO.class, vo -> {
            MapUtils.findAndThen(clientMap, vo.getClientId(),
                    client -> vo.setClientCode(client.getCode()).setClientName(client.getName())
                            .setClientNickname(client.getNickname()));
            MapUtils.findAndThen(unitMeasureMap, vo.getSizeUnitId(),
                    unit -> vo.setSizeUnitName(unit.getName()));
            MapUtils.findAndThen(unitMeasureMap, vo.getWeightUnitId(),
                    unit -> vo.setWeightUnitName(unit.getName()));
            MapUtils.findAndThen(userMap, vo.getInspectorUserId(),
                    user -> vo.setInspectorName(user.getNickname()));
        });
    }

}
