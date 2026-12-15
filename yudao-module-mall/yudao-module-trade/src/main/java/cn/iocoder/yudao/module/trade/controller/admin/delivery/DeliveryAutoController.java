package cn.iocoder.yudao.module.trade.controller.admin.delivery;

import io.swagger.v3.oas.annotations.Parameter;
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

@Tag(name = "管理后台 - 自动寄件", description = "供管理后台使用，涵盖自动寄件相关接口。各操作按接口权限和业务条件执行。")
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
    @Operation(summary = "分页查询自动寄件配置", description = "分页查询当前租户自动寄件配置；响应不提供完整凭据。")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-config:query')")
    @ApiAccessLog(responseEnable = false)
    public CommonResult<PageResult<DeliveryAutoConfigRespVO>> getConfigPage(@Valid PageParam page) {
        return success(configService.getConfigPage(page));
    }

    @GetMapping("/config")
    @Operation(summary = "查询自动寄件配置", description = "查看指定自动寄件配置的可公开管理字段，不返回完整凭据。")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-config:query')")
    @ApiAccessLog(responseEnable = false)
    @Parameter(name = "id", description = "自动寄件编号", required = true)
    public CommonResult<DeliveryAutoConfigRespVO> getConfig(@RequestParam("id") Long id) {
        return success(configService.getConfig(id));
    }

    @GetMapping("/providers")
    @Operation(summary = "查询已接入的寄件平台", description = "列出可选的普通快递寄件平台及显示名称，不查询或执行寄件。")
    @PreAuthorize("@ss.hasAnyPermissions('trade:delivery:auto-config:query', 'trade:delivery:auto-log:query', 'trade:order:query')")
    public CommonResult<List<DeliveryAutoConfigService.ProviderOption>> getProviders() {
        return success(configService.getProviders());
    }

    @GetMapping("/local-providers")
    @Operation(summary = "查询同城配送服务商选项", description = "列出可配置的同城配送服务商，不代表当前租户已启用。")
    @PreAuthorize("@ss.hasAnyPermissions('trade:delivery:pick-up-store:query', 'trade:delivery:pick-up-store:create',"
            + " 'trade:delivery:pick-up-store:update', 'trade:delivery:auto-log:query', 'trade:order:query')")
    public CommonResult<List<ProviderOption>> getLocalProviders() {
        return success(localDeliveryCheckoutService.getProviders());
    }

    @PostMapping("/config")
    @Operation(summary = "新增自动寄件配置", description = "新增当前租户的寄件平台配置；服务端校验平台、参数及相关配置。")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-config:update')")
    @ApiAccessLog(requestEnable = false)
    public CommonResult<Long> createConfig(@Valid @RequestBody DeliveryAutoConfigReqVO req) {
        return success(saveConfig(null, req));
    }

    @PutMapping("/config")
    @Operation(summary = "更新自动寄件配置", description = "更新当前租户指定寄件配置，不在响应返回完整凭据。")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-config:update')")
    @ApiAccessLog(requestEnable = false)
    @Parameter(name = "id", description = "自动寄件编号", required = true)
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
    @Operation(summary = "查询自动寄件日志", description = "分页查询当前租户寄件任务、运单与异常告警状态，可用于人工核对。")
    @PreAuthorize("@ss.hasPermission('trade:delivery:auto-log:query')"
            + " || (#req.orderId != null && @ss.hasPermission('trade:order:query'))")
    public CommonResult<PageResult<DeliveryAutoLogRespVO>> getLogPage(@Valid DeliveryAutoLogPageReqVO req) {
        return success(autoService.getLogPage(req));
    }

    @GetMapping("/order-status")
    @Operation(summary = "查询订单的自动寄件状态", description = "查询指定订单关联的自动寄件进度，不直接发起平台寄件。")
    @PreAuthorize("@ss.hasPermission('trade:order:query')")
    @Parameter(name = "orderId", description = "交易订单编号", required = true)
    public CommonResult<DeliveryAutoService.OrderShipmentStatus> getOrderStatus(@RequestParam("orderId") Long orderId) {
        return success(autoService.getOrderStatus(orderId));
    }

    @PostMapping("/submit")
    @Operation(summary = "立即向快递平台提交寄件", description = "仅为符合发货和售后状态的订单申请自动寄件；已有在途或待确认的任务不重复提交。")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    @Parameter(name = "orderId", description = "交易订单编号", required = true)
    @Parameter(name = "deliveryType", description = "配送方式", required = false)
    public CommonResult<DeliveryAutoLogRespVO> submit(@RequestParam("orderId") Long orderId,
                                                       @RequestParam(value = "deliveryType", required = false) Integer deliveryType) {
        if (DeliveryTypeEnum.isLocal(deliveryType)) {
            localDeliveryService.submit(orderId, true);
            return success(autoService.getOrderStatus(orderId).latest());
        }
        return success(autoService.submit(orderId));
    }

    @PostMapping("/refresh")
    @Operation(summary = "同步快递平台寄件状态", description = "同步已有寄件任务的平台状态并尝试补齐结果，不新建寄件请求。")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    @Parameter(name = "id", description = "自动寄件编号", required = true)
    public CommonResult<Boolean> refresh(@RequestParam("id") Long id) {
        autoService.refresh(id);
        return success(true);
    }

    @PostMapping("/release")
    @Operation(summary = "登记平台已核实无需寄件，解除重复下单锁定", description = "仅在人工在平台核实原请求结果后，解除满足条件的异常寄件占用。")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    @Parameter(name = "id", description = "自动寄件编号", required = true)
    public CommonResult<Boolean> release(@RequestParam("id") Long id) {
        autoService.release(id);
        return success(true);
    }

    @PostMapping("/resend-notice")
    @Operation(summary = "重发寄件异常站内信", description = "重排确认可重试的寄件异常告警。邮件进入发送队列并不等于已投递；结果不明的邮件不盲目重发。")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    @Parameter(name = "id", description = "自动寄件编号", required = true)
    public CommonResult<Boolean> resendNotice(@RequestParam("id") Long id) {
        autoService.resendFailureNotice(id);
        return success(true);
    }

    @PostMapping(value = "/callback/{tenantId}/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    @Operation(summary = "接收快递100寄件回调", description = "接收快递100寄件任务状态通知。服务端核验签名并匹配既有寄件记录后才处理，不创建寄件任务。")
    @PermitAll
    @TenantIgnore
    @ApiAccessLog(requestEnable = false)
    @Parameter(name = "tenantId", description = "寄件任务所属租户编号", required = true)
    @Parameter(name = "id", description = "自动寄件编号", required = true)
    @Parameter(name = "taskId", description = "任务编号", required = true)
    @Parameter(name = "sign", description = "服务商回调校验签名", required = true)
    @Parameter(name = "param", description = "服务商回调参数", required = true)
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
    @Operation(summary = "接收同城配送服务商回调", description = "接收同城服务商回传；匹配既有任务并由服务端验证后推进状态。")
    @PermitAll
    @TenantIgnore
    @ApiAccessLog(requestEnable = false)
    @Parameter(name = "tenantId", description = "寄件任务所属租户编号", required = true)
    @Parameter(name = "requestNo", description = "同城配送请求编号", required = true)
    public CommonResult<Boolean> receiveLocalCallback(@PathVariable("tenantId") Long tenantId,
                                                       @PathVariable("requestNo") String requestNo,
                                                       @Parameter(hidden = true) @RequestHeader Map<String, String> headers,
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
