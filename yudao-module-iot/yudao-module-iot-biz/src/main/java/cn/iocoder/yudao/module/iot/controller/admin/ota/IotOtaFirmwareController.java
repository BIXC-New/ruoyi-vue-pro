package cn.iocoder.yudao.module.iot.controller.admin.ota;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.iot.controller.admin.ota.vo.firmware.IotOtaFirmwareCreateReqVO;
import cn.iocoder.yudao.module.iot.controller.admin.ota.vo.firmware.IotOtaFirmwarePageReqVO;
import cn.iocoder.yudao.module.iot.controller.admin.ota.vo.firmware.IotOtaFirmwareRespVO;
import cn.iocoder.yudao.module.iot.controller.admin.ota.vo.firmware.IotOtaFirmwareUpdateReqVO;
import cn.iocoder.yudao.module.iot.dal.dataobject.ota.IotOtaFirmwareDO;
import cn.iocoder.yudao.module.iot.dal.dataobject.product.IotProductDO;
import cn.iocoder.yudao.module.iot.service.ota.IotOtaFirmwareService;
import cn.iocoder.yudao.module.iot.service.product.IotProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - IoT OTA 固件", description = "提供OTA 固件相关接口，负责管理固件、升级任务和设备升级进度。")
@RestController
@RequestMapping("/iot/ota/firmware")
@Validated
public class IotOtaFirmwareController {

    @Resource
    private IotOtaFirmwareService otaFirmwareService;
    @Resource
    private IotProductService productService;

    @PostMapping("/create")
    @Operation(summary = "创建 OTA 固件", description = "提交固件名称、固件描述、版本号、产品编号，创建 OTA 固件；返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('iot:ota-firmware:create')")
    public CommonResult<Long> createOtaFirmware(@Valid @RequestBody IotOtaFirmwareCreateReqVO createReqVO) {
        return success(otaFirmwareService.createOtaFirmware(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新 OTA 固件", description = "提交固件编号、固件名称、固件描述，更新 OTA 固件；返回操作结果。")
    @PreAuthorize("@ss.hasPermission('iot:ota-firmware:update')")
    public CommonResult<Boolean> updateOtaFirmware(@Valid @RequestBody IotOtaFirmwareUpdateReqVO updateReqVO) {
        otaFirmwareService.updateOtaFirmware(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除 OTA 固件", description = "传入编号，删除 OTA 固件；返回操作结果。")
    @Parameter(name = "id", description = "固件编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('iot:ota-firmware:delete')")
    public CommonResult<Boolean> deleteOtaFirmware(@RequestParam("id") Long id) {
        otaFirmwareService.deleteOtaFirmware(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "查询 OTA 固件", description = "传入编号，查询 OTA 固件；返回OTA 固件详情。")
    @PreAuthorize("@ss.hasPermission('iot:ota-firmware:query')")
    public CommonResult<IotOtaFirmwareRespVO> getOtaFirmware(@Parameter(description = "升级固件编号") @RequestParam("id") Long id) {
        IotOtaFirmwareDO firmware = otaFirmwareService.getOtaFirmware(id);
        if (firmware == null) {
            return success(null);
        }
        return success(BeanUtils.toBean(firmware, IotOtaFirmwareRespVO.class, o -> {
            IotProductDO product = productService.getProduct(firmware.getProductId());
            if (product != null) {
                o.setProductName(product.getName());
            }
        }));
    }

    @GetMapping("/page")
    @Operation(summary = "查询 OTA 固件分页", description = "按固件名称、产品标识、创建时间等筛选条件和分页参数，查询 OTA 固件分页；返回当前页记录和总条数。")
    @PreAuthorize("@ss.hasPermission('iot:ota-firmware:query')")
    public CommonResult<PageResult<IotOtaFirmwareRespVO>> getOtaFirmwarePage(@Valid IotOtaFirmwarePageReqVO pageReqVO) {
        PageResult<IotOtaFirmwareDO> pageResult = otaFirmwareService.getOtaFirmwarePage(pageReqVO);
        return success(BeanUtils.toBean(pageResult, IotOtaFirmwareRespVO.class));
    }

}
