package cn.iocoder.yudao.module.fms.controller.admin.closing;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.fms.controller.admin.closing.vo.FmsClosingQueryReqVO;
import cn.iocoder.yudao.module.fms.controller.admin.closing.vo.FmsClosingSchemeRespVO;
import cn.iocoder.yudao.module.fms.controller.admin.closing.vo.FmsClosingSchemeSaveReqVO;
import cn.iocoder.yudao.module.fms.controller.admin.closing.vo.FmsProfitLossSettingsSaveReqVO;
import cn.iocoder.yudao.module.fms.controller.admin.closing.vo.FmsSpecialClosingSettingsSaveReqVO;
import cn.iocoder.yudao.module.fms.service.closing.FmsClosingSchemeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "管理后台 - FMS 结账方案", description = "财务管理模块中负责结账方案相关请求，例如获得结账方案列表、创建结账方案、修改结账方案。")
@RestController
@RequestMapping("/fms/closing/scheme")
@Validated
public class FmsClosingSchemeController {

    @Resource
    private FmsClosingSchemeService closingSchemeService;

    @GetMapping("/list")
    @Operation(summary = "获得结账方案列表", description = "获得结账方案列表，查询范围以显式传入的编号和筛选条件为准。")
    @PreAuthorize("@ss.hasPermission('fms:closing:query')")
    public CommonResult<List<FmsClosingSchemeRespVO>> getClosingSchemeList(@Valid FmsClosingQueryReqVO queryReqVO) {
        return success(closingSchemeService.getClosingSchemeList(queryReqVO, getLoginUserId()));
    }

    @PostMapping("/create")
    @Operation(summary = "创建结账方案", description = "使用请求体中的字段创建结账方案，返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('fms:closing:update')")
    public CommonResult<Long> createClosingScheme(@Valid @RequestBody FmsClosingSchemeSaveReqVO createReqVO) {
        return success(closingSchemeService.createClosingScheme(createReqVO, getLoginUserId()));
    }

    @PutMapping("/update")
    @Operation(summary = "修改结账方案", description = "使用请求提交的值修改结账方案。")
    @PreAuthorize("@ss.hasPermission('fms:closing:update')")
    public CommonResult<Boolean> updateClosingScheme(@Valid @RequestBody FmsClosingSchemeSaveReqVO updateReqVO) {
        closingSchemeService.updateClosingScheme(updateReqVO, getLoginUserId());
        return success(true);
    }

    @PutMapping("/update-profit-loss-settings")
    @Operation(summary = "保存结转损益设置", description = "按请求体指定的业务对象执行保存结转损益设置。")
    @PreAuthorize("@ss.hasPermission('fms:closing:update')")
    public CommonResult<Long> saveProfitLossSettings(@Valid @RequestBody FmsProfitLossSettingsSaveReqVO saveReqVO) {
        return success(closingSchemeService.saveProfitLossSettings(saveReqVO, getLoginUserId()));
    }

    @PutMapping("/update-special-settings")
    @Operation(summary = "保存专用结转设置", description = "按请求体指定的业务对象执行保存专用结转设置。")
    @PreAuthorize("@ss.hasPermission('fms:closing:update')")
    public CommonResult<Boolean> updateSpecialClosingSettings(@Valid @RequestBody FmsSpecialClosingSettingsSaveReqVO updateReqVO) {
        closingSchemeService.updateSpecialClosingSettings(updateReqVO, getLoginUserId());
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除结账方案", description = "按请求指定的编号删除结账方案。")
    @PreAuthorize("@ss.hasPermission('fms:closing:update')")
    public CommonResult<Boolean> deleteClosingScheme(@Parameter(description = "账套编号", required = true) @RequestParam("accountSetId") @NotNull Long accountSetId,
                                                     @Parameter(description = "结账方案编号", required = true) @RequestParam("id") @NotNull Long id) {
        closingSchemeService.deleteClosingScheme(accountSetId, id, getLoginUserId());
        return success(true);
    }

}
