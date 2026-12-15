package cn.iocoder.yudao.module.trade.controller.admin.config;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.trade.controller.admin.config.vo.MallLocaleSaveReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.config.vo.TradeConfigRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.config.vo.TradeConfigSaveReqVO;
import cn.iocoder.yudao.module.trade.convert.config.TradeConfigConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.service.config.MallLocaleService;
import cn.iocoder.yudao.module.trade.service.config.TradeConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.validation.Valid;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 交易中心配置", description = "供管理后台使用，涵盖交易中心配置相关接口。各操作按接口权限和业务条件执行。")
@RestController
@RequestMapping("/trade/config")
@Validated
public class TradeConfigController {

    @Resource
    private TradeConfigService tradeConfigService;
    @Resource
    private MallLocaleService mallLocaleService;

    @Value("${yudao.tencent-lbs-key}")
    private String tencentLbsKey;

    @GetMapping("/mall-language")
    @Operation(summary = "获得商城默认语言", description = "获得商城默认语言。按请求参数和交易中心配置的当前业务规则处理。")
    @PreAuthorize("@ss.hasPermission('trade:config:query')")
    public CommonResult<String> getMallLanguage() {
        return success(mallLocaleService.getDefaultLocale());
    }

    @PutMapping("/mall-language")
    @Operation(summary = "保存商城默认语言", description = "保存商城默认语言。按请求参数和交易中心配置的当前业务规则处理。")
    @PreAuthorize("@ss.hasPermission('trade:config:save')")
    public CommonResult<Boolean> saveMallLanguage(@Valid @RequestBody MallLocaleSaveReqVO reqVO) {
        mallLocaleService.saveDefaultLocale(reqVO.getLanguage());
        return success(true);
    }

    @PutMapping("/save")
    @Operation(summary = "更新交易中心配置", description = "对指定交易中心配置应用请求中的变更，服务端校验对象及当前状态。")
    @PreAuthorize("@ss.hasPermission('trade:config:save')")
    public CommonResult<Boolean> updateConfig(@Valid @RequestBody TradeConfigSaveReqVO updateReqVO) {
        tradeConfigService.saveTradeConfig(updateReqVO);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "获得交易中心配置", description = "根据请求标识查询指定交易中心配置的明细。")
    @PreAuthorize("@ss.hasPermission('trade:config:query')")
    public CommonResult<TradeConfigRespVO> getConfig() {
        TradeConfigDO config = tradeConfigService.getTradeConfig();
        TradeConfigRespVO configVO = TradeConfigConvert.INSTANCE.convert(config);
        if (configVO != null) {
            configVO.setTencentLbsKey(tencentLbsKey);
        }
        return success(configVO);
    }

}
