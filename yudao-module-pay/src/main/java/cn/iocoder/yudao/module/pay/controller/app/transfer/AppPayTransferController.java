package cn.iocoder.yudao.module.pay.controller.app.transfer;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.pay.service.transfer.PayTransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "用户 APP - 转账单", description = "同步支付系统中的转账处理状态。")
@RestController
@RequestMapping("/pay/transfer")
@Validated
@Slf4j
public class AppPayTransferController {

    @Resource
    private PayTransferService transferService;

    @org.springframework.beans.factory.annotation.Value("${yudao.tenant.enable:true}")
    private boolean tenantEnabled;

    @GetMapping("/sync")
    @Operation(summary = "同步转账单", description = "同步指定转账单的渠道状态；接口处理成功不代表转账已到账。")
    // 目的：解决微信转账的异步回调可能有延迟的问题
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    public CommonResult<Boolean> syncTransfer(@RequestParam("id") Long id) {
        var member = cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUser();
        Long contextTenant = cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.getTenantId();
        if (member == null || member.getId() == null
                || !cn.iocoder.yudao.framework.common.enums.UserTypeEnum.MEMBER.getValue().equals(member.getUserType())
                || (tenantEnabled && (contextTenant == null || !contextTenant.equals(member.getTenantId())
                || cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.isIgnore()))) {
            throw cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception(
                    cn.iocoder.yudao.module.pay.enums.ErrorCodeConstants.PAY_TRANSFER_NOT_FOUND);
        }
        transferService.syncMemberTransfer(id, tenantEnabled ? contextTenant : 0L, member.getId());
        return success(true);
    }

}
