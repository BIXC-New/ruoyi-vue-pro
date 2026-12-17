package cn.iocoder.yudao.module.infra.controller.app.file;

import cn.iocoder.yudao.module.infra.framework.file.MediaBudget;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.infra.controller.app.file.vo.AppFileUploadReqVO;
import cn.iocoder.yudao.module.infra.service.file.FileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import cn.iocoder.yudao.module.infra.framework.file.core.utils.FileTypeUtils;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.infra.enums.ErrorCodeConstants.FILE_TYPE_NOT_ALLOWED;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "用户 App - 文件存储", description = "提供会员图片上传，不签发可重放的直传凭证。")
@RestController
@RequestMapping("/infra/file")
@Validated
public class AppFileController {

    @Resource
    private MediaBudget mediaBudget;

    @Resource
    private FileService fileService;

    @PostMapping("/upload")
    @Operation(summary = "上传文件", description = "会员上传 JPEG、PNG、GIF 或 WebP 图片，单张不超过 8 MiB，受会员及租户额度限制。")
    @Parameter(name = "file", description = "文件附件", required = true,
            schema = @Schema(type = "string", format = "binary"))
    public CommonResult<String> uploadFile(@Valid AppFileUploadReqVO uploadReqVO) throws Exception {
        MultipartFile file = uploadReqVO.getFile();
        mediaBudget.upload(file.getSize());
        try (InputStream content = new BufferedInputStream(file.getInputStream())) {
            String type = FileTypeUtils.getMineType(content, null);
            String extension = switch (type) {
                case "image/jpeg" -> ".jpg";
                case "image/png" -> ".png";
                case "image/gif" -> ".gif";
                case "image/webp" -> ".webp";
                default -> throw exception(FILE_TYPE_NOT_ALLOWED);
            };
            return success(fileService.createFile(content, file.getSize(), UUID.randomUUID() + extension,
                    uploadReqVO.getDirectory(), type));
        }
    }
}
