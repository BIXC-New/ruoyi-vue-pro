package cn.iocoder.yudao.module.trade.controller.admin.payment;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.trade.service.payment.MallAppPaymentService;
import cn.iocoder.yudao.module.trade.service.payment.MallAppPaymentService.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequiredArgsConstructor
@RequestMapping("/trade/mall-app/pay-binding")
@Tag(name="管理后台 - 商城应用支付绑定",description="在同租户内配置商城应用的实际支付应用和启用渠道。")
public class MallAppPaymentController {
    private final MallAppPaymentService service;

    @GetMapping("/get")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app:query') && @ss.hasPermission('pay:app:query')")
    @Operation(summary="读取支付绑定",description="查询指定商城应用已配置的支付应用及渠道。")
    public CommonResult<Binding> get(@Parameter(description="商城应用的编号") @RequestParam("appId") Long appId) {
        return success(service.get(appId));
    }

    @PutMapping("/update")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app:update') && @ss.hasPermission('pay:app:update')")
    @Operation(summary="更新支付绑定",description="绑定或解绑指定商城应用的支付配置；仅影响新订单。")
    public CommonResult<Boolean> update(@RequestBody Binding input) {
        service.update(input);
        return success(true);
    }

    @GetMapping("/options")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app:query') && @ss.hasPermission('pay:app:query')")
    @Operation(summary="获取可选支付应用",description="仅返回当前租户配置完整、启用的应用；附商城应用编号时按小程序身份筛选微信渠道。")
    public CommonResult<List<Option>> options(@RequestParam(value="appId", required=false) Long appId) {
        return success(service.options(appId));
    }
}
