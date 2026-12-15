package cn.iocoder.yudao.module.trade.controller.admin.order;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.trade.service.exception.TradeMoneyService;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.PaymentRequest;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.Query;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.Result;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 交易异常处理", description = "查询并处理未能关单、关闭后收到付款等异常；涉及资金的动作需相应权限。")
@RestController
@RequestMapping("/trade/order-exception")
public class TradeOrderExceptionController {
    private static final String CAN_HANDLE = "@ss.hasPermission('trade:order-exception:query')"
            + " and @ss.hasPermission('trade:order:query') and @ss.hasPermission('trade:order:update')"
            + " and @ss.hasPermission('pay:order:query')";

    @Resource
    private TradeMoneyService money;
    @Resource
    private TradeOrderExceptionService exceptionService;

    @GetMapping("/page")
    @Operation(summary = "分页查询异常订单", description = "按类型和筛选条件查看当前租户异常交易处理队列，不在读取时变更资金状态。")
    @PreAuthorize("@ss.hasPermission('trade:order-exception:query') and @ss.hasPermission('trade:order:query')")
    public CommonResult<Result> page(@Valid Query query) {
        return success(exceptionService.page(query));
    }

    @PutMapping("/claim")
    @Operation(summary = "领取异常处理任务", description = "领取符合条件的异常处理事项，便于运营人员跟进。")
    @PreAuthorize(CAN_HANDLE)
    public CommonResult<Boolean> claim(@Valid @RequestBody PaymentRequest request) {
        money.claim(request);
        return success(true);
    }

    @PutMapping("/retry-close")
    @Operation(summary = "重新核对并关闭支付单", description = "对可处理的待关单异常重新核对并关闭支付单，不会再次扣费。")
    @PreAuthorize(CAN_HANDLE)
    public CommonResult<Boolean> retryClose(@Valid @RequestBody PaymentRequest request) {
        money.retryClose(request);
        return success(true);
    }

    @PutMapping("/refund-closed")
    @Operation(summary = "发起已关单异常退款", description = "仅在已关闭订单核实存在实收后提交异常退款，按支付原单及服务端核定金额处理。")
    @PreAuthorize(CAN_HANDLE + " and @ss.hasPermission('trade:after-sale:refund') and @ss.hasPermission('pay:refund:query')")
    public CommonResult<Boolean> refundClosed(@Valid @RequestBody PaymentRequest request) {
        money.refund(request, getClientIP());
        return success(true);
    }
}
