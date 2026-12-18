package cn.iocoder.yudao.module.infra.controller.admin.file;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.infra.service.file.FileConfigProjection;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.config.FileConfigPageReqVO;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.config.FileConfigRespVO;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.config.FileConfigSaveReqVO;
import cn.iocoder.yudao.module.infra.dal.dataobject.file.FileConfigDO;
import cn.iocoder.yudao.module.infra.service.file.FileConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 文件配置", description = "管理端维护存储连接和默认存储配置，按现有权限调用。")
@RestController
@RequestMapping("/infra/file-config")
@Validated
@ApiAccessLog(sanitizeKeys = "config")
public class FileConfigController {

    @Resource
    private FileConfigService fileConfigService;

    @PostMapping("/create")
    @Operation(summary = "创建文件配置", description = "新增一个供文件读写使用的存储配置，返回配置编号。")
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('infra:file-config:create')")
    public CommonResult<Long> createFileConfig(@Valid @RequestBody FileConfigSaveReqVO createReqVO) {
        return success(fileConfigService.createFileConfig(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新文件配置", description = "更新指定存储配置的登记信息和连接参数，修改后影响使用该配置的文件操作。")
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('infra:file-config:update')")
    public CommonResult<Boolean> updateFileConfig(@Valid @RequestBody FileConfigSaveReqVO updateReqVO) {
        fileConfigService.updateFileConfig(updateReqVO);
        return success(true);
    }

    @PutMapping("/update-master")
    @Operation(summary = "更新文件配置为 Master", description = "将指定存储配置设为默认上传配置，可能影响后续文件的存储位置。")
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('infra:file-config:update')")
    public CommonResult<Boolean> updateFileConfigMaster(@Parameter(description = "文件配置记录的编号。") @RequestParam("id") Long id) {
        fileConfigService.updateFileConfigMaster(id);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除文件配置", description = "删除指定文件存储配置，不同于删除某个已登记文件。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('infra:file-config:delete')")
    public CommonResult<Boolean> deleteFileConfig(@RequestParam("id") Long id) {
        fileConfigService.deleteFileConfig(id);
        return success(true);
    }

    @DeleteMapping("/delete-list")
    @Operation(summary = "批量删除文件配置", description = "按编号列表批量删除文件存储配置，调用前请确认不再依赖所选配置。")
    @Parameter(name = "ids", description = "编号列表", required = true)
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('infra:file-config:delete')")
    public CommonResult<Boolean> deleteFileConfigList(@RequestParam("ids") List<Long> ids) {
        fileConfigService.deleteFileConfigList(ids);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "获得文件配置", description = "按编号读取一个文件存储配置，供有配置查询权限的管理员查看。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('infra:file-config:query')")
    public CommonResult<FileConfigRespVO> getFileConfig(@RequestParam("id") Long id) {
        FileConfigDO config = fileConfigService.getFileConfig(id);
        return success(FileConfigProjection.view(config));
    }

    @GetMapping("/page")
    @Operation(summary = "获得文件配置分页", description = "按存储配置条件分页查询已登记配置，返回配置列表和总数。")
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('infra:file-config:query')")
    public CommonResult<PageResult<FileConfigRespVO>> getFileConfigPage(@Valid FileConfigPageReqVO pageVO) {
        PageResult<FileConfigDO> pageResult = fileConfigService.getFileConfigPage(pageVO);
        return success(new PageResult<>(pageResult.getList().stream().map(FileConfigProjection::view).toList(), pageResult.getTotal()));
    }

    @PostMapping("/test")
    @Operation(summary = "测试文件配置是否正确", description = "向指定存储上传一张测试图片并返回访问地址；会写入测试对象，不只是检查配置是否存在。")
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('infra:file-config:update')")
    public CommonResult<String> testFileConfig(@Parameter(description = "文件配置记录的编号。") @RequestParam("id") Long id) throws Exception {
        String url = fileConfigService.testFileConfig(id);
        return success(url);
    }
}
