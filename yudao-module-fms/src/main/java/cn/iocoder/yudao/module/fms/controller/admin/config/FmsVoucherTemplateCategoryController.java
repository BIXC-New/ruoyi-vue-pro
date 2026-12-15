package cn.iocoder.yudao.module.fms.controller.admin.config;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.fms.controller.admin.config.vo.vouchertemplatecategory.FmsVoucherTemplateCategoryRespVO;
import cn.iocoder.yudao.module.fms.controller.admin.config.vo.vouchertemplatecategory.FmsVoucherTemplateCategorySaveReqVO;
import cn.iocoder.yudao.module.fms.dal.dataobject.config.FmsVoucherTemplateCategoryDO;
import cn.iocoder.yudao.module.fms.service.config.FmsAccountSetService;
import cn.iocoder.yudao.module.fms.service.config.FmsVoucherTemplateService;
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
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "管理后台 - FMS 凭证模板分类", description = "财务管理模块中负责凭证模板分类相关请求，例如获得凭证模板分类精简列表。")
@RestController
@RequestMapping("/fms/config/voucher-template-category")
@Validated
public class FmsVoucherTemplateCategoryController {

    @Resource
    private FmsVoucherTemplateService voucherTemplateService;
    @Resource
    private FmsAccountSetService accountSetService;

    @PostMapping("/create")
    @Operation(summary = "创建凭证模板分类", description = "使用请求体中的字段创建凭证模板分类，返回新记录编号。")
    @PreAuthorize("@ss.hasPermission('fms:config:voucher-template-category:create')")
    public CommonResult<Long> createTemplateCategory(
            @Valid @RequestBody FmsVoucherTemplateCategorySaveReqVO createReqVO) {
        return success(voucherTemplateService.createTemplateCategory(createReqVO, getLoginUserId()));
    }

    @PutMapping("/update")
    @Operation(summary = "修改凭证模板分类", description = "使用请求提交的值修改凭证模板分类。")
    @PreAuthorize("@ss.hasPermission('fms:config:voucher-template-category:update')")
    public CommonResult<Boolean> updateTemplateCategory(
            @Valid @RequestBody FmsVoucherTemplateCategorySaveReqVO updateReqVO) {
        voucherTemplateService.updateTemplateCategory(updateReqVO, getLoginUserId());
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除凭证模板分类", description = "按请求指定的编号删除凭证模板分类。")
    @PreAuthorize("@ss.hasPermission('fms:config:voucher-template-category:delete')")
    public CommonResult<Boolean> deleteTemplateCategory(@Parameter(description = "账套编号", required = true) @RequestParam("accountSetId") @NotNull Long accountSetId,
                                                        @Parameter(description = "凭证模板分类编号", required = true) @RequestParam("id") @NotNull Long id) {
        voucherTemplateService.deleteTemplateCategory(accountSetId, id, getLoginUserId());
        return success(true);
    }

    @GetMapping("/list")
    @Operation(summary = "获得凭证模板分类列表", description = "获得凭证模板分类列表，查询范围以显式传入的编号和筛选条件为准。")
    @PreAuthorize("@ss.hasPermission('fms:config:voucher-template-category:query')")
    public CommonResult<List<FmsVoucherTemplateCategoryRespVO>> getTemplateCategoryList(
            @Parameter(description = "账套编号", required = true) @RequestParam("accountSetId") @NotNull Long accountSetId) {
        accountSetService.validateAccountSetReadPermission(accountSetId, getLoginUserId());
        List<FmsVoucherTemplateCategoryDO> categories = voucherTemplateService.getTemplateCategoryList(accountSetId);
        return success(BeanUtils.toBean(categories, FmsVoucherTemplateCategoryRespVO.class));
    }

    @GetMapping("/simple-list")
    @Operation(summary = "获得凭证模板分类精简列表", description = "主要用于前端的下拉选项")
    public CommonResult<List<FmsVoucherTemplateCategoryRespVO>> getTemplateCategorySimpleList(
            @Parameter(description = "账套编号", required = true) @RequestParam("accountSetId") @NotNull Long accountSetId) {
        accountSetService.validateAccountSetReadPermission(accountSetId, getLoginUserId());
        List<FmsVoucherTemplateCategoryDO> categories = voucherTemplateService.getTemplateCategoryList(accountSetId);
        return success(convertList(categories, category -> new FmsVoucherTemplateCategoryRespVO()
                .setId(category.getId()).setName(category.getName())));
    }

}
