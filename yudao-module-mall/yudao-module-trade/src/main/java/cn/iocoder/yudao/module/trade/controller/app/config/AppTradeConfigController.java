package cn.iocoder.yudao.module.trade.controller.app.config;

import cn.hutool.core.util.ObjUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.TradeAppAfterSaleReasons;
import cn.iocoder.yudao.module.trade.controller.app.config.vo.AppTradeConfigRespVO;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleWayEnum;
import cn.iocoder.yudao.module.trade.convert.config.TradeConfigConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.service.config.MallLocaleService;
import cn.iocoder.yudao.module.trade.service.config.TradeConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.PermitAll;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "用户 App - 交易配置", description = "供商城买家使用，涵盖交易配置相关接口。涉及个人记录的操作按当前账户范围处理。")
@RestController
@RequestMapping("/trade/config")
@RequiredArgsConstructor
@Validated
@Slf4j
public class AppTradeConfigController {

    @Resource
    private TradeConfigService tradeConfigService;
    @Resource
    private MallLocaleService mallLocaleService;

    @Value("${yudao.tencent-lbs-key}")
    private String tencentLbsKey;

    @GetMapping("/mall-language")
    @Operation(summary = "获得商城默认语言", description = "获得商城默认语言。按请求参数和交易配置的当前业务规则处理。")
    @PermitAll
    public CommonResult<String> getMallLanguage() {
        return success(mallLocaleService.getDefaultLocale());
    }

    @GetMapping("/get")
    @Operation(summary = "获得交易配置", description = "根据请求标识查询指定交易配置的明细。")
    @PermitAll
    public CommonResult<AppTradeConfigRespVO> getTradeConfig() {
        TradeConfigDO config = ObjUtil.defaultIfNull(tradeConfigService.getTradeConfig(), new TradeConfigDO());
        AppTradeConfigRespVO result = TradeConfigConvert.INSTANCE.convert02(config).setTencentLbsKey(tencentLbsKey);
        if (!MallLanguage.CHINESE.equals(MallLanguage.current())) {
            result.setAfterSaleRefundReasons(TradeAppAfterSaleReasons.localizedChoices(config, AfterSaleWayEnum.REFUND.getWay()));
            result.setAfterSaleReturnReasons(TradeAppAfterSaleReasons.localizedChoices(config, AfterSaleWayEnum.RETURN_AND_REFUND.getWay()));
        }
        return success(result);
    }

}
