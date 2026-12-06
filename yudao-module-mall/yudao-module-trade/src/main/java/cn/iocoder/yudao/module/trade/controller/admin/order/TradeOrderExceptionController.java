package cn.iocoder.yudao.module.trade.controller.admin.order;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.Query;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionModels.Result;
import cn.iocoder.yudao.module.trade.service.exception.TradeOrderExceptionService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequestMapping("/trade/order-exception")
public class TradeOrderExceptionController {
    @Resource
    private TradeOrderExceptionService exceptionService;

    @GetMapping("/page")
    @PreAuthorize("@ss.hasPermission('trade:order-exception:query') and @ss.hasPermission('trade:order:query')")
    public CommonResult<Result> page(@Valid Query query) {
        return success(exceptionService.page(query));
    }
}
