package cn.iocoder.yudao.module.trade.controller.admin.delivery;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.tenant.core.aop.TenantIgnore;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto.DeliveryAutoConfigReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto.DeliveryAutoConfigRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto.DeliveryAutoLogPageReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto.DeliveryAutoLogRespVO;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryAutoConfigService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryAutoService;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryCheckoutService;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryProviderConfigService.ProviderOption;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_AUTO_CONFIG_INVALID;

@Tag(name = "管理后台 - 自动寄件")
@RestController
@RequestMapping("/trade/delivery/auto")
@Validated
@Slf4j
public class DeliveryAutoController {

    @Resource
    private DeliveryAutoConfigService configService;
    @Resource
    private DeliveryAutoService autoService;

    @Resource
    private LocalDeliveryService localDeliveryService;

    @Resource
    private LocalDeliveryCheckoutService localDeliveryCheckoutService;

    @GetMapping("/config-page")
    @Operation(summary = "分页查询自动寄件配置")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-config:query')")
    @ApiAccessLog(responseEnable = false)
    public CommonResult<PageResult<DeliveryAutoConfigRespVO>> getConfigPage(@Valid PageParam page) {
        return success(configService.getConfigPage(page));
    }

    @GetMapping("/config")
    @Operation(summary = "查询自动寄件配置")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-config:query')")
    @ApiAccessLog(responseEnable = false)
    public CommonResult<DeliveryAutoConfigRespVO> getConfig(@RequestParam("id") Long id) {
        return success(configService.getConfig(id));
    }

    @GetMapping("/providers")
    @Operation(summary = "查询已接入的寄件平台")
    @PreAuthorize("@ss.hasAnyPermissions('trade:delivery:auto-config:query', 'trade:delivery:auto-log:query', 'trade:order:query')")
    public CommonResult<List<DeliveryAutoConfigService.ProviderOption>> getProviders() {
        return success(configService.getProviders());
    }

    @GetMapping("/local-providers")
    @Operation(summary = "查询同城配送服务商选项")
    @PreAuthorize("@ss.hasAnyPermissions('trade:delivery:pick-up-store:query', 'trade:delivery:pick-up-store:create',"
            + " 'trade:delivery:pick-up-store:update', 'trade:delivery:auto-log:query', 'trade:order:query')")
    public CommonResult<List<ProviderOption>> getLocalProviders() {
        return success(localDeliveryCheckoutService.getProviders());
    }

    @PostMapping("/config")
    @Operation(summary = "新增自动寄件配置")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-config:update')")
    @ApiAccessLog(requestEnable = false)
    public CommonResult<Long> createConfig(@Valid @RequestBody DeliveryAutoConfigReqVO req) {
        return success(saveConfig(null, req));
    }

    @PutMapping("/config")
    @Operation(summary = "更新自动寄件配置")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-config:update')")
    @ApiAccessLog(requestEnable = false)
    public CommonResult<Boolean> updateConfig(@RequestParam("id") Long id,
                                              @Valid @RequestBody DeliveryAutoConfigReqVO req) {
        saveConfig(id, req);
        return success(true);
    }

    private Long saveConfig(Long id, DeliveryAutoConfigReqVO req) {
        try {
            return configService.saveConfig(id, req);
        } catch (ServiceException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            // 避免带密钥的配置请求进入全局异常日志。
            log.warn("[saveConfig][保存自动寄件配置异常({})]", ex.getClass().getSimpleName());
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "配置暂时无法保存，请检查服务端配置");
        }
    }

    @GetMapping("/log-page")
    @Operation(summary = "查询自动寄件日志")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-log:query')"
            + " || (#req.orderId != null && @ss.hasPermission('trade:order:query'))")
    public CommonResult<PageResult<DeliveryAutoLogRespVO>> getLogPage(@Valid DeliveryAutoLogPageReqVO req) {
        return success(autoService.getLogPage(req));
    }

    @GetMapping("/order-status")
    @Operation(summary = "查询订单的自动寄件状态")
    @PreAuthorize("@ss.hasPermission('trade:order:query')")
    public CommonResult<DeliveryAutoService.OrderShipmentStatus> getOrderStatus(@RequestParam("orderId") Long orderId) {
        return success(autoService.getOrderStatus(orderId));
    }

    @PostMapping("/submit")
    @Operation(summary = "立即向快递平台提交寄件")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<DeliveryAutoLogRespVO> submit(@RequestParam("orderId") Long orderId,
                                                       @RequestParam(value = "deliveryType", required = false) Integer deliveryType) {
        if (DeliveryTypeEnum.isLocal(deliveryType)) {
            localDeliveryService.submit(orderId, true);
            return success(autoService.getOrderStatus(orderId).latest());
        }
        return success(autoService.submit(orderId));
    }

    @PostMapping("/refresh")
    @Operation(summary = "同步快递平台寄件状态")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> refresh(@RequestParam("id") Long id) {
        autoService.refresh(id);
        return success(true);
    }

    @PostMapping("/release")
    @Operation(summary = "登记平台已核实无需寄件，解除重复下单锁定")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> release(@RequestParam("id") Long id) {
        autoService.release(id);
        return success(true);
    }

    @PostMapping("/resend-notice")
    @Operation(summary = "重发寄件异常站内信")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> resendNotice(@RequestParam("id") Long id) {
        autoService.resendFailureNotice(id);
        return success(true);
    }

    @PostMapping(value = "/callback/{tenantId}/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    @Operation(summary = "接收快递100签名回调")
    @PermitAll
    @TenantIgnore
    @ApiAccessLog(requestEnable = false)
    public CallbackResponse receiveCallback(@PathVariable("tenantId") Long tenantId, @PathVariable("id") Long id,
                                            @RequestParam("taskId") String taskId, @RequestParam("sign") String sign,
                                            @RequestParam("param") String param) {
        try {
            boolean accepted = TenantUtils.execute(tenantId, () -> autoService.acknowledgeCallback(id, taskId, sign, param));
            return accepted ? new CallbackResponse(true, "200", "成功")
                    : new CallbackResponse(false, "400", "无效回调");
        } catch (RuntimeException ex) {
            log.warn("[receiveCallback][租户({}) 寄件日志({}) 回调处理失败({})]", tenantId, id,
                    ex.getClass().getSimpleName());
            return new CallbackResponse(false, "500", "回调暂时无法处理");
        }
    }

    @PostMapping("/local-callback/{tenantId}/{requestNo}")
    @Operation(summary = "接收同城配送服务商回调")
    @PermitAll
    @TenantIgnore
    @ApiAccessLog(requestEnable = false)
    public CommonResult<Boolean> receiveLocalCallback(@PathVariable("tenantId") Long tenantId,
                                                       @PathVariable("requestNo") String requestNo,
                                                       @RequestHeader Map<String, String> headers,
                                                       @RequestBody String body) {
        if (!requestNo.matches("[a-fA-F0-9]{32}") || body.length() > 32768) {
            return success(false);
        }
        return success(TenantUtils.execute(tenantId,
                () -> localDeliveryService.acknowledgeCallback(requestNo, headers, body)));
    }

    public record CallbackResponse(boolean result, String returnCode, String message) {
    }

}
