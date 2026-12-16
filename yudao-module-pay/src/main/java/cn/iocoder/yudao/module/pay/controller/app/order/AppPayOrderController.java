package cn.iocoder.yudao.module.pay.controller.app.order;

import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.ObjUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.pay.controller.admin.order.vo.PayOrderRespVO;
import cn.iocoder.yudao.module.pay.controller.admin.order.vo.PayOrderSubmitRespVO;
import cn.iocoder.yudao.module.pay.controller.app.order.vo.AppPayOrderSubmitReqVO;
import cn.iocoder.yudao.module.pay.controller.app.order.vo.AppPayOrderSubmitRespVO;
import cn.iocoder.yudao.module.pay.dal.dataobject.order.PayOrderDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.wallet.PayWalletDO;
import cn.iocoder.yudao.module.pay.enums.PayChannelEnum;
import cn.iocoder.yudao.module.pay.enums.order.PayOrderStatusEnum;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.wallet.WalletPayClient;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import cn.iocoder.yudao.module.pay.service.wallet.PayWalletService;
import com.google.common.collect.Maps;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;

import static cn.iocoder.yudao.framework.web.core.util.MallAppWechatCompatibility.requireLegacy;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;
import static cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils.getLoginUserType;
import static cn.iocoder.yudao.module.pay.enums.ErrorCodeConstants.PAY_ORDER_NOT_FOUND;

@Tag(name = "用户 APP - 支付订单", description = "查询本人的支付订单并提交支付请求。")
@RestController
@RequestMapping("/pay/order")
@Validated
@Slf4j
public class AppPayOrderController {

    @Resource
    private PayOrderService payOrderService;
    @Resource
    private PayWalletService payWalletService;

    @GetMapping("/get")
    @Operation(summary = "获得支付订单", description = "查询当前登录用户所属的支付单；找不到或不属于本人时返回空。仅等待支付的订单可请求同步，然后读取服务端最新状态。")
    @Parameters({
            @Parameter(name = "id", description = "编号", example = "1024"),
            @Parameter(name = "no", description = "支付订单号", example = "Pxxx"),
            @Parameter(name = "sync", description = "是否同步", example = "true")
    })
    public CommonResult<PayOrderRespVO> getOrder(@RequestParam(value = "id", required = false) Long id,
                                                 @RequestParam(value = "no", required = false) String no,
                                                 @RequestParam(value = "sync", required = false) Boolean sync) {
        PayOrderDO order = null;
        if (CharSequenceUtil.isNotEmpty(no)) {
            order = payOrderService.getOrder(no);
        }
        if (ObjUtil.isNull(order) && ObjUtil.isNotNull(id)) {
            order = payOrderService.getOrder(id);
        }
        if (order == null) {
            return success(null);
        }
        // 重要：校验订单是否是当前用户，避免越权
        if (!isLoginUserOrder(order) || !java.util.Objects.equals(order.getMallAppId(),
                cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext.current())) {
            return success(null);
        }

        // sync 仅在等待支付
        if (Boolean.TRUE.equals(sync) && PayOrderStatusEnum.isWaiting(order.getStatus())) {
            payOrderService.syncOrderQuietly(order.getId());
            // 重新查询，因为同步后，可能会有变化
            order = payOrderService.getLatestOrder(order.getId());
        }
        return success(BeanUtils.toBean(order, PayOrderRespVO.class));
    }

    @PostMapping("/submit")
    @cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "提交支付订单", description = "为当前登录用户自己的支付单发起选定渠道的支付。返回渠道交互信息和服务端支付状态，不能把提交成功当作到账。")
    public CommonResult<AppPayOrderSubmitRespVO> submitPayOrder(@Valid @RequestBody AppPayOrderSubmitReqVO reqVO) {
        boolean miniWechat = PayChannelEnum.WX_LITE.getCode().equals(reqVO.getChannelCode());
        if (!miniWechat) {
            requireLegacy(java.util.Arrays.stream(PayChannelEnum.values())
                    .anyMatch(channel -> channel.name().startsWith("WX_") && channel.getCode().equals(reqVO.getChannelCode())));
        }
        Long storefront = cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext.current();
        if (miniWechat && storefront != null && (getLoginUserId() == null
                || !cn.iocoder.yudao.framework.common.enums.UserTypeEnum.MEMBER.getValue().equals(getLoginUserType()))) {
            throw exception(PAY_ORDER_NOT_FOUND);
        }
        // 1. 重要：校验订单是否是当前用户，避免越权
        PayOrderDO order = payOrderService.getOrder(reqVO.getId());
        if (order == null || !isLoginUserOrder(order)) {
            throw exception(PAY_ORDER_NOT_FOUND);
        }

        if (!Objects.equals(order.getMallAppId(), storefront)) {
            throw exception(PAY_ORDER_NOT_FOUND);
        }
        // 2. 钱包支付事，需要额外传 user_id 和 user_type
        if (Objects.equals(reqVO.getChannelCode(), PayChannelEnum.WALLET.getCode())) {
            if (order.getMallAppId() != null || reqVO.getChannelExtras() == null) {
                reqVO.setChannelExtras(Maps.newHashMapWithExpectedSize(1));
            }
            PayWalletDO wallet = payWalletService.getOrCreateWallet(getLoginUserId(), getLoginUserType());
            reqVO.getChannelExtras().put(WalletPayClient.WALLET_ID_KEY, String.valueOf(wallet.getId()));
        }

        // 3. 提交支付
        PayOrderSubmitRespVO respVO = payOrderService.submitOrder(reqVO, getClientIP());
        return success(BeanUtils.toBean(respVO, AppPayOrderSubmitRespVO.class));
    }

    /**
     * 判断订单是否属于当前登录用户，需同时匹配用户编号和用户类型
     *
     * 相关 issue：https://github.com/YunaiV/ruoyi-vue-pro/issues/1303
     *
     * @param order 支付订单
     * @return 是否属于
     */
    private boolean isLoginUserOrder(PayOrderDO order) {
        // 缺少归属的早期支付单不能在会员端仅凭支付单号读取或提交。
        return order.getUserId() != null && order.getUserType() != null
                && ObjUtil.equal(order.getUserId(), getLoginUserId())
                && ObjUtil.equal(order.getUserType(), getLoginUserType());
    }

}
