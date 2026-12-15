package cn.iocoder.yudao.module.promotion.controller.admin.diy;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.promotion.controller.admin.diy.vo.template.*;
import cn.iocoder.yudao.module.promotion.convert.diy.DiyTemplateConvert;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyPageDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyTemplateDO;
import cn.iocoder.yudao.module.promotion.service.diy.DiyPageService;
import cn.iocoder.yudao.module.promotion.service.diy.DiyTemplateService;
import cn.iocoder.yudao.module.promotion.service.diy.DiyExportService;
import jakarta.servlet.http.HttpServletResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import cn.iocoder.yudao.module.promotion.service.diy.DiyImportService;
import cn.iocoder.yudao.module.promotion.controller.admin.diy.vo.DiyImportRespVO;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 装修模板", description = "供管理后台使用，涵盖装修模板相关接口。各操作按接口权限和业务条件执行。")
@RestController
@RequestMapping("/promotion/diy-template")
@Validated
public class DiyTemplateController {

    @Resource
    private DiyTemplateService diyTemplateService;
    @Resource
    private DiyPageService diyPageService;

    @Resource
    private DiyImportService diyImportService;

    @Resource
    private DiyExportService diyExportService;

    @GetMapping("/export")
    @Operation(summary = "下载装修模板 ZIP", description = "下载装修模板相关文件；不修改业务数据。")
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:query')")
    @Parameter(name = "id", description = "装修模板编号", required = true)
    public void exportTemplate(@RequestParam("id") Long id, HttpServletResponse response) throws Exception {
        byte[] zip = diyExportService.exportTemplate(id);
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename=\"diy-template-" + id + ".zip\"");
        response.setContentLength(zip.length);
        response.getOutputStream().write(zip);
    }

    @PostMapping(value = "/import", consumes = "multipart/form-data")
    @Operation(summary = "导入装修 ZIP 包", description = "校验装修包格式并保存素材，新建装修模板后返回记录编号和素材列表。")
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:create')")
    @Parameter(name = "name", description = "导入后创建的装修模板名称，最多 64 个字符。", required = true)
    public CommonResult<DiyImportRespVO> importPackage(
            @Parameter(description = "与当前装修入口对应的 ZIP 文件，最大 10 MB。") @RequestParam("file") MultipartFile file,
            @RequestParam("name") @NotBlank @Size(max = 64) String name) throws IOException {
        return success(diyImportService.importPackage(file, name, true));
    }

    @PostMapping("/create")
    @Operation(summary = "创建装修模板", description = "使用提交的数据创建装修模板，由服务端校验必填项和业务条件。")
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:create')")
    public CommonResult<Long> createDiyTemplate(@Valid @RequestBody DiyTemplateCreateReqVO createReqVO) {
        return success(diyTemplateService.createDiyTemplate(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新装修模板", description = "对指定装修模板应用请求中的变更，服务端校验对象及当前状态。")
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:update')")
    public CommonResult<Boolean> updateDiyTemplate(@Valid @RequestBody DiyTemplateUpdateReqVO updateReqVO) {
        diyTemplateService.updateDiyTemplate(updateReqVO);
        return success(true);
    }

    @PutMapping("/use")
    @Operation(summary = "使用装修模板", description = "切换后台指定的装修模板为当前使用模板。")
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:use')")
    @Parameter(name = "id", description = "装修模板编号", required = true)
    public CommonResult<Boolean> useDiyTemplate(@RequestParam("id") Long id) {
        diyTemplateService.useDiyTemplate(id);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除装修模板", description = "删除指定装修模板；是否可操作由服务端校验。")
    @Parameter(name = "id", description = "装修模板编号", required = true)
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:delete')")
    public CommonResult<Boolean> deleteDiyTemplate(@RequestParam("id") Long id) {
        diyTemplateService.deleteDiyTemplate(id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "获得装修模板", description = "根据请求标识查询指定装修模板的明细。")
    @Parameter(name = "id", description = "装修模板编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:query')")
    public CommonResult<DiyTemplateRespVO> getDiyTemplate(@RequestParam("id") Long id) {
        DiyTemplateDO diyTemplate = diyTemplateService.getDiyTemplate(id);
        return success(DiyTemplateConvert.INSTANCE.convert(diyTemplate));
    }

    @GetMapping("/page")
    @Operation(summary = "获得装修模板分页", description = "按请求条件分页查询装修模板，返回记录列表和总数。")
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:query')")
    public CommonResult<PageResult<DiyTemplateRespVO>> getDiyTemplatePage(@Valid DiyTemplatePageReqVO pageVO) {
        PageResult<DiyTemplateDO> pageResult = diyTemplateService.getDiyTemplatePage(pageVO);
        return success(DiyTemplateConvert.INSTANCE.convertPage(pageResult));
    }

    // TODO @疯狂：这个要不和 getDiyTemplate 合并，然后 DiyTemplateRespVO 里面直接把 DiyPagePropertyRespVO 也加上。减少 VO 好了，管理后台 get 多返回点数据，也问题不大的。目的，还是想尽可能降低大家的理解成本哈；
    @GetMapping("/get-property")
    @Operation(summary = "获得装修模板属性", description = "按模板编号读取装修配置，用于预览或编辑，不发布新模板。")
    @Parameter(name = "id", description = "装修模板编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:query')")
    public CommonResult<DiyTemplatePropertyRespVO> getDiyTemplateProperty(@RequestParam("id") Long id) {
        DiyTemplateDO diyTemplate = diyTemplateService.getDiyTemplate(id);
        List<DiyPageDO> pages = diyPageService.getDiyPageByTemplateId(id);
        return success(DiyTemplateConvert.INSTANCE.convertPropertyVo(diyTemplate, pages));
    }

    // TODO @疯狂：这个接口，要不和 useDiyTemplate 合并成一个，然后 VO 改成我们新的 VO 规范。不改的字段，就不传递。
    @PutMapping("/update-property")
    @Operation(summary = "更新装修模板属性", description = "对指定装修模板应用请求中的变更，服务端校验对象及当前状态。")
    @PreAuthorize("@ss.hasPermission('promotion:diy-template:update')")
    public CommonResult<Boolean> updateDiyTemplateProperty(@Valid @RequestBody DiyTemplatePropertyUpdateRequestVO updateReqVO) {
        diyTemplateService.updateDiyTemplateProperty(updateReqVO);
        return success(true);
    }

}
