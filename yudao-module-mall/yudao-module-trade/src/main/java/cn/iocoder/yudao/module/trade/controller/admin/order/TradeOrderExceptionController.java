package cn.iocoder.yudao.module.trade.controller.admin.order;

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
    @PreAuthorize("@ss.hasPermission('trade:order-exception:query') and @ss.hasPermission('trade:order:query')")
    public CommonResult<Result> page(@Valid Query query) {
        return success(exceptionService.page(query));
    }

    @PutMapping("/claim")
    @PreAuthorize(CAN_HANDLE)
    public CommonResult<Boolean> claim(@Valid @RequestBody PaymentRequest request) {
        money.claim(request);
        return success(true);
    }

    @PutMapping("/retry-close")
    @PreAuthorize(CAN_HANDLE)
    public CommonResult<Boolean> retryClose(@Valid @RequestBody PaymentRequest request) {
        money.retryClose(request);
        return success(true);
    }

    @PutMapping("/refund-closed")
    @PreAuthorize(CAN_HANDLE + " and @ss.hasPermission('trade:after-sale:refund') and @ss.hasPermission('pay:refund:query')")
    public CommonResult<Boolean> refundClosed(@Valid @RequestBody PaymentRequest request) {
        money.refund(request, getClientIP());
        return success(true);
    }
}
