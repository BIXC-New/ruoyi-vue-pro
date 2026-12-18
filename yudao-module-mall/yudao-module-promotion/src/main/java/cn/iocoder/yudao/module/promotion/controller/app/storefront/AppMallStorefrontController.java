package cn.iocoder.yudao.module.promotion.controller.app.storefront;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.tenant.core.aop.TenantIgnore;
import cn.iocoder.yudao.module.promotion.service.storefront.MallStorefrontService;
import cn.iocoder.yudao.module.promotion.service.storefront.MallStorefrontService.Bootstrap;
import cn.iocoder.yudao.module.promotion.service.storefront.MallStorefrontService.PublicPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.constraints.Pattern;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.promotion.service.storefront.MallStorefrontService.KEY;

/**
 * 公开入口只全局解析应用标识，装修快照始终在解析得到的租户内查询。
 */
@Tag(name = "用户端 - 商城应用", description = "解析商城应用并读取公开发布的装修。应用标识不是身份凭据。")
@RestController
@RequestMapping("/promotion/mall-storefront")
@Validated
public class AppMallStorefrontController {

    @Resource
    private MallStorefrontService storefront;

    @GetMapping("/bootstrap")
    @PermitAll
    @TenantIgnore
    @Operation(summary = "读取商城应用启动配置", description = "按应用标识或微信 AppID 定位启用的商城并读取公开装修；两个标识只传一个。")
    public CommonResult<Bootstrap> bootstrap(
            @Parameter(description = "公开应用标识") @RequestParam(value = "appKey", required = false) @Pattern(regexp = KEY) String key,
            @Parameter(description = "公开微信 AppID") @RequestParam(value = "miniAppId", required = false) @Pattern(regexp = "wx[a-z0-9]{16}") String miniId,
            @Parameter(description = "可选应用标识校验") @RequestHeader(value = "X-Mall-App", required = false) @Pattern(regexp = KEY) String header) {
        return success(storefront.bootstrap(key, miniId, header));
    }

    @GetMapping("/page")
    @PermitAll
    @TenantIgnore
    @Operation(summary = "读取已发布的应用页面", description = "仅返回指定启用应用下已发布且启用的独立页面。")
    public CommonResult<PublicPage> page(
            @Parameter(description = "公开应用标识") @RequestParam("appKey") @Pattern(regexp = KEY) String key,
            @Parameter(description = "应用内页面标识") @RequestParam("pageKey") @Pattern(regexp = KEY) String page,
            @Parameter(description = "可选应用标识校验") @RequestHeader(value = "X-Mall-App", required = false) @Pattern(regexp = KEY) String header) {
        return success(storefront.page(key, page, header));
    }

}
