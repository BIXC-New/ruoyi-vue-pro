package cn.iocoder.yudao.module.promotion.controller.admin.storefront;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.promotion.service.storefront.MallStorefrontService;
import cn.iocoder.yudao.module.promotion.service.storefront.MallStorefrontService.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 商城应用页面", description = "维护并发布当前商城应用的独立装修页面。")
@RestController
@RequestMapping("/promotion/mall-app-page")
@Validated
public class MallAppPageController {

    @Resource
    private MallStorefrontService storefront;

    @GetMapping("/list")
    @Operation(summary = "查询应用独立页面", description = "列出当前租户内指定应用的页面管理记录。")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app-page:query')")
    public CommonResult<List<Page>> list(@Parameter(description = "商城应用编号") @RequestParam("appId") @Positive long appId) {
        return success(storefront.listPages(appId));
    }

    @PostMapping("/create")
    @Operation(summary = "创建应用页面", description = "将当前租户的独立装修页配置为应用页面，尚不会发布。")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app-page:create')")
    public CommonResult<Long> create(@Valid @RequestBody Page input) {
        return success(storefront.createPage(input));
    }

    @PutMapping("/update")
    @Operation(summary = "更新应用页面", description = "修改管理资料；已发布内容保持不变，停用立即生效。")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app-page:update')")
    public CommonResult<Boolean> update(@Valid @RequestBody Page input) {
        storefront.updatePage(input);
        return success(true);
    }

    @PutMapping("/publish")
    @Operation(summary = "发布应用页面", description = "更新该应用页面的公开快照，不修改原装修页。")
    @PreAuthorize("@ss.hasPermission('promotion:mall-app-page:publish')")
    public CommonResult<Boolean> publish(@Valid @RequestBody Publish input) {
        storefront.publishPage(input.id());
        return success(true);
    }

    public record Publish(@NotNull @Positive Long id) {
    }

}
