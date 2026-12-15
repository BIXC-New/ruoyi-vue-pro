package cn.iocoder.yudao.module.mes.controller.admin.wm.barcode;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.mes.controller.admin.wm.barcode.vo.config.MesWmBarcodeConfigPageReqVO;
import cn.iocoder.yudao.module.mes.controller.admin.wm.barcode.vo.config.MesWmBarcodeConfigRespVO;
import cn.iocoder.yudao.module.mes.controller.admin.wm.barcode.vo.config.MesWmBarcodeConfigSaveReqVO;
import cn.iocoder.yudao.module.mes.dal.dataobject.wm.barcode.MesWmBarcodeConfigDO;
import cn.iocoder.yudao.module.mes.service.wm.barcode.MesWmBarcodeConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - MES 条码配置", description = "提供条码配置相关接口，负责处理仓库单据、库存流转与盘点。")
@RestController
@RequestMapping("/mes/wm/barcode-config")
@Validated
public class MesWmBarcodeConfigController {

    @Resource
    private MesWmBarcodeConfigService barcodeConfigService;

    @PostMapping("/create")
    @Operation(summary = "创建条码配置", description = "提交条码格式、业务类型、内容格式模板，创建条码配置；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('mes:wm-barcode-config:create')")
    public CommonResult<Long> createBarcodeConfig(@Valid @RequestBody MesWmBarcodeConfigSaveReqVO createReqVO) {
        return success(barcodeConfigService.createBarcodeConfig(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新条码配置", description = "提交编号、条码格式、业务类型、内容格式模板，更新条码配置；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('mes:wm-barcode-config:update')")
    public CommonResult<Boolean> updateBarcodeConfig(@Valid @RequestBody MesWmBarcodeConfigSaveReqVO updateReqVO) {
        barcodeConfigService.updateBarcodeConfig(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除条码配置", description = "传入编号，删除条码配置；返回操作结果。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@ss.hasPermission('mes:wm-barcode-config:delete')")
    public CommonResult<Boolean> deleteBarcodeConfig(@RequestParam("id") Long id) {
        barcodeConfigService.deleteBarcodeConfig(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询条码配置", description = "传入编号，查询条码配置；返回条码配置详情。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('mes:wm-barcode-config:query')")
    public CommonResult<MesWmBarcodeConfigRespVO> getBarcodeConfig(@RequestParam("id") Long id) {
        MesWmBarcodeConfigDO config = barcodeConfigService.getBarcodeConfig(id);
        return success(BeanUtils.toBean(config, MesWmBarcodeConfigRespVO.class));
    }

    @GetMapping("/page")
    @Operation(summary = "查询条码配置分页", description = "按条码格式、业务类型、是否自动生成、状态等筛选条件和分页参数，查询条码配置分页；返回当前页记录和总条数。")
    @PreAuthorize("@ss.hasPermission('mes:wm-barcode-config:query')")
    public CommonResult<PageResult<MesWmBarcodeConfigRespVO>> getBarcodeConfigPage(
            @Valid MesWmBarcodeConfigPageReqVO pageReqVO) {
        PageResult<MesWmBarcodeConfigDO> pageResult = barcodeConfigService.getBarcodeConfigPage(pageReqVO);
        return success(BeanUtils.toBean(pageResult, MesWmBarcodeConfigRespVO.class));
    }

}
