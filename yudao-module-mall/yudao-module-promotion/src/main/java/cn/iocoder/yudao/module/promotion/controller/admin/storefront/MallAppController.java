package cn.iocoder.yudao.module.promotion.controller.admin.storefront;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.promotion.service.storefront.MallStorefrontService;
import cn.iocoder.yudao.module.promotion.service.storefront.MallStorefrontService.App;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 商城应用", description = "维护本租户的商城应用和装修发布。")
@RestController
@RequestMapping("/promotion/mall-app")
@Validated
public class MallAppController {

    @Resource
    private MallStorefrontService storefront;

    @GetMapping("/list")
    @Operation(summary = "查询商城应用", description = "列出当前租户的商城应用。")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app:query')")
    public CommonResult<List<App>> list() {
        return success(storefront.listApps());
    }

    @PostMapping("/create")
    @Operation(summary = "创建商城应用", description = "创建独立的商城发布入口，不自动开放微信登录或支付。")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app:create')")
    public CommonResult<Long> create(@Valid @RequestBody App input) {
        return success(storefront.createApp(input));
    }

    @PutMapping("/update")
    @Operation(summary = "更新商城应用", description = "更改当前租户应用资料和启用状态。")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app:update')")
    public CommonResult<Boolean> update(@Valid @RequestBody App input) {
        storefront.updateApp(input);
        return success(true);
    }

    @PutMapping("/publish")
    @Operation(summary = "发布应用装修", description = "从当前租户模板生成应用公开装修快照，不修改原模板。")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app:publish')")
    public CommonResult<Boolean> publish(@Valid @RequestBody Publish input) {
        storefront.publishApp(input.id(), input.templateId());
        return success(true);
    }

    public record Publish(@NotNull @Positive Long id, @NotNull @Positive Long templateId) {
    }

}
