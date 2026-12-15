package cn.iocoder.yudao.module.trade.controller.admin.delivery;

import io.swagger.v3.oas.annotations.Parameter;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.local.LocalDeliveryProviderRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.local.LocalDeliveryProviderSaveReqVO;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryProviderConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_LOCAL_PROVIDER_CONFIG_INVALID;

@Tag(name = "管理后台 - 跑腿服务商配置", description = "供管理后台使用，涵盖跑腿服务商配置相关接口。各操作按接口权限和业务条件执行。")
@RestController
@RequestMapping("/trade/delivery/local-provider")
@Validated
@RequiredArgsConstructor
@Slf4j
public class LocalDeliveryProviderConfigController {

    private final LocalDeliveryProviderConfigService configService;

    @GetMapping("/page")
    @Operation(summary = "查询跑腿服务商配置", description = "按请求条件分页查询跑腿服务商配置，返回记录列表和总数。")
    @PreAuthorize("@ss.hasPermission('trade:delivery:local-provider:query')")
    public CommonResult<PageResult<LocalDeliveryProviderRespVO>> getConfigPage(@Valid PageParam pageParam) {
        return success(configService.getConfigPage(pageParam));
    }

    @GetMapping("/get")
    @Operation(summary = "查询跑腿服务商配置详情", description = "根据请求标识查询指定跑腿服务商配置的明细。")
    @PreAuthorize("@ss.hasPermission('trade:delivery:local-provider:query')")
    @Parameter(name = "id", description = "跑腿服务商配置编号", required = true)
    public CommonResult<LocalDeliveryProviderRespVO> getConfig(@RequestParam("id") Long id) {
        return success(configService.getConfig(id));
    }

    @PostMapping("/create")
    @Operation(summary = "新增跑腿服务商配置", description = "使用提交的数据创建跑腿服务商配置，由服务端校验必填项和业务条件。")
    @PreAuthorize("@ss.hasPermission('trade:delivery:local-provider:update')")
    @ApiAccessLog(requestEnable = false)
    public CommonResult<Long> createConfig(@Valid @RequestBody LocalDeliveryProviderSaveReqVO request) {
        return success(saveConfig(null, request));
    }

    @PutMapping("/update")
    @Operation(summary = "更新跑腿服务商配置", description = "对指定跑腿服务商配置应用请求中的变更，服务端校验对象及当前状态。")
    @PreAuthorize("@ss.hasPermission('trade:delivery:local-provider:update')")
    @ApiAccessLog(requestEnable = false)
    @Parameter(name = "id", description = "跑腿服务商配置编号", required = true)
    public CommonResult<Boolean> updateConfig(@RequestParam("id") Long id,
                                              @Valid @RequestBody LocalDeliveryProviderSaveReqVO request) {
        saveConfig(id, request);
        return success(true);
    }

    private Long saveConfig(Long id, LocalDeliveryProviderSaveReqVO request) {
        try {
            return configService.saveConfig(id, request);
        } catch (ServiceException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.warn("[saveConfig][跑腿服务商配置({})保存失败({})]", id, ex.getClass().getSimpleName());
            throw exception(DELIVERY_LOCAL_PROVIDER_CONFIG_INVALID, "保存失败，请检查平台密钥加密配置");
        }
    }

}
