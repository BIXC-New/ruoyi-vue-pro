package cn.iocoder.yudao.module.infra.service.file;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.date.LocalDateTimeUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.ObjectUtil;
import org.springframework.beans.factory.annotation.Value;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.http.HttpUtils;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.file.FileCreateReqVO;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.file.FilePageReqVO;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.file.FilePresignedUrlRespVO;
import cn.iocoder.yudao.module.infra.dal.dataobject.file.FileDO;
import cn.iocoder.yudao.module.infra.dal.mysql.file.FileMapper;
import cn.iocoder.yudao.module.infra.framework.file.core.client.FileClient;
import cn.iocoder.yudao.module.infra.framework.file.core.utils.FilePathUtils;
import cn.iocoder.yudao.module.infra.framework.file.core.utils.FileTypeUtils;
import com.google.common.annotations.VisibleForTesting;
import jakarta.annotation.Resource;
import lombok.SneakyThrows;
import org.apache.tika.mime.MimeTypes;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.InputStream;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static cn.hutool.core.date.DatePattern.PURE_DATE_PATTERN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;
import static cn.iocoder.yudao.module.infra.enums.ErrorCodeConstants.*;

/**
 * 文件 Service 实现类
 *
 * @author 芋道源码
 */
@Service
public class FileServiceImpl implements FileService {

    private static final String ADMIN_UPLOAD_PATH = "admin-presigned";
    private static final Duration ADMIN_UPLOAD_TTL = Duration.ofMinutes(10);
    private static final long MAX_ADMIN_DIRECT_UPLOAD_BYTES = 100L * 1024 * 1024;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 允许上传的文件类型，可按业务需要调整
     */
    private static final Set<String> ALLOWED_FILE_TYPES = Set.of(
            // 图片
            "image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp",
            "image/vnd.microsoft.icon", "image/tiff", "image/avif", "image/heic", "image/heif", "image/svg+xml",
            // 文档
            "application/pdf", "text/plain", "text/csv", "text/markdown", "text/html", "application/xhtml+xml",
            "application/xml", "application/json", "application/epub+zip", "message/rfc822", "application/vnd.ms-outlook",
            "application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            // 压缩包
            "application/zip", "application/x-rar-compressed", "application/x-7z-compressed", "application/gzip",
            // 音视频
            "audio/mpeg", "audio/vnd.wave", "audio/vorbis", "audio/ogg", "audio/opus", "audio/mp4", "audio/webm",
            "audio/x-aac", "audio/x-flac", "audio/amr", "audio/x-ms-wma",
            "video/mp4", "video/quicktime", "video/x-msvideo", "video/webm", "video/x-ms-wmv", "video/x-flv",
            "application/x-matroska", "video/x-matroska"
    );

    /**
     * 允许上传的二进制文件后缀，例如说 IoT OTA 固件的 .bin
     *
     * 为什么不直接放行 application/octet-stream？它也是所有未知后缀、未知内容的识别结果，放行后等于不限制类型。
     * 所以只放行这里的后缀，并且上传内容也必须识别为 application/octet-stream（不能是可执行文件、脚本、HTML 等）
     */
    private static final Set<String> ALLOWED_BINARY_EXTENSIONS = Set.of("bin");

    @Value("${yudao.tenant.enable:true}")
    private boolean multiTenant = true;

    private long owner() {
        if (!multiTenant) {
            return 0L;
        }
        Long id = TenantContextHolder.getTenantId();
        if (id == null || id <= 0 || TenantContextHolder.isIgnore()) {
            throw exception(cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN);
        }
        return id;
    }

    @Resource
    private FileConfigService fileConfigService;

    @Resource
    private FileMapper fileMapper;

    @Override
    public List<FileDO> getFileListByUrls(java.util.Collection<String> urls) {
        return urls == null || urls.isEmpty() ? List.of() : fileMapper.selectListByUrls(owner(), urls);
    }

    @Override
    public PageResult<FileDO> getFilePage(FilePageReqVO pageReqVO) {
        return fileMapper.selectPage(owner(), pageReqVO);
    }

    @Override
    @SneakyThrows
    public String createFile(byte[] content, String name, String directory, String type) {
        // 1.1 处理 name 的合法性，禁止携带目录路径
        name = FilePathUtils.validateFileName(name);

        // 1.2.1 校验文件内容和类型，不信任客户端传入的 type
        if (ArrayUtil.isEmpty(content)) {
            throw exception(FILE_IS_EMPTY);
        }
        type = FileTypeUtils.getMineType(content, name);
        validateContentType(type, name);
        // 1.2.2 处理 name 为空的情况
        if (StrUtil.isEmpty(name)) {
            name = DigestUtil.sha256Hex(content);
        }
        name = appendExtension(name, type);

        // 2.1 生成上传的 path，需要保证唯一
        String path = generateUploadPath(name, directory);
        // 2.2 上传到文件存储器
        FileClient client = fileConfigService.getMasterFileClient();
        Assert.notNull(client, "客户端(master) 不能为空");
        String url = client.upload(content, path, type);

        // 3. 保存到数据库
        fileMapper.insert(new FileDO().setOwnerTenantId(owner()).setConfigId(client.getId())
                .setName(name).setPath(path).setUrl(url)
                .setType(type).setSize((long) content.length));
        return url;
    }

    @Override
    @SneakyThrows
    public String createFile(InputStream content, long size, String name, String directory, String type) {
        // 1.1 处理 name 的合法性，禁止携带目录路径
        name = FilePathUtils.validateFileName(name);
        if (size <= 0) {
            throw exception(FILE_IS_EMPTY);
        }
        File tempFile = null;
        try {
            // 1.2 name 为空时按内容摘要命名：先边读边写到临时文件计算摘要，再从临时文件上传，不把整个文件读入内存
            if (StrUtil.isEmpty(name)) {
                tempFile = FileUtil.createTempFile();
                FileUtil.writeFromStream(content, tempFile, false);
                name = DigestUtil.sha256Hex(tempFile);
                size = tempFile.length();
            }
            try (InputStream tempInput = tempFile != null ? FileUtil.getInputStream(tempFile) : null) {
                // 支持 mark / reset，类型探测只读取文件头部，读取后重置，上传时不丢失头部内容
                InputStream input = new BufferedInputStream(tempInput != null ? tempInput : content);
                return doCreateFile(input, size, name, directory);
            }
        } finally {
            FileUtil.del(tempFile);
        }
    }

    private String doCreateFile(InputStream content, long size, String name, String directory) throws Exception {
        // 1.1 校验文件内容非空和实际类型，不信任客户端传入的 type
        content.mark(1);
        if (content.read() < 0) {
            throw exception(FILE_IS_EMPTY);
        }
        content.reset();
        String type = FileTypeUtils.getMineType(content, name);
        validateContentType(type, name);
        // 1.2 如果 name 没有后缀，则按类型补充后缀
        name = appendExtension(name, type);

        // 2.1 生成上传的 path，需要保证唯一
        String path = generateUploadPath(name, directory);
        // 2.2 边读边写到文件存储器
        FileClient client = fileConfigService.getMasterFileClient();
        Assert.notNull(client, "客户端(master) 不能为空");
        String url = client.upload(content, size, path, type);

        // 3. 保存到数据库
        fileMapper.insert(new FileDO().setOwnerTenantId(owner()).setConfigId(client.getId())
                .setName(name).setPath(path).setUrl(url)
                .setType(type).setSize(size));
        return url;
    }

    /**
     * 校验文件的实际类型：必须在允许上传的类型内，且图片、二进制文件的后缀与实际类型一致
     *
     * @param type 文件内容探测的类型
     * @param name 文件名
     */
    private void validateContentType(String type, String name) {
        String nameType = StrUtil.isNotEmpty(FileUtil.extName(name)) ? validateFileType(name) : null;
        if (!isAllowedFileType(type, name)
                // 图片、二进制文件（例如说 .bin 固件）：内容识别的类型，必须与后缀一致
                || ((FileTypeUtils.isImage(nameType) || isAllowedBinaryFile(nameType, name))
                    && ObjectUtil.notEqual(type, nameType))) {
            throw exception(FILE_TYPE_NOT_ALLOWED);
        }
    }

    /**
     * 如果 name 没有后缀，则按文件类型补充后缀
     *
     * @param name 文件名
     * @param type 文件类型
     * @return 文件名
     */
    private static String appendExtension(String name, String type) {
        if (StrUtil.isNotEmpty(FileUtil.extName(name))) {
            return name;
        }
        String extension = FileTypeUtils.getExtension(type);
        return StrUtil.isNotEmpty(extension) ? name + extension : name;
    }

    @VisibleForTesting
    String generateUploadPath(String name, String directory) {
        // 1.1 处理 name 和 directory 的合法性
        name = FilePathUtils.validateFileName(name);
        FilePathUtils.validatePath(name);
        FilePathUtils.validateDirectory(directory);
        if (isAdminUploadPath(directory)) {
            throw exception(FILE_PATH_INVALID);
        }
        // 文件名仅作显示；对象键不可用同一个原文件名覆盖，且租户前缀由服务端生成。
        String ext = FileUtil.extName(name);
        String path = "tenants/" + owner() + "/" + (StrUtil.isBlank(directory) ? "" : directory + "/")
                + LocalDateTimeUtil.format(LocalDateTimeUtil.now(), PURE_DATE_PATTERN) + "/"
                + UUID.randomUUID() + (StrUtil.isBlank(ext) ? "" : "." + ext);
        if (path.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 512) {
            throw exception(FILE_PATH_INVALID);
        }
        return path;
    }


    @Override
    public FilePresignedUrlRespVO presignAdminPutUrl(String name, String directory) {
        validateFileType(name);
        String path = ADMIN_UPLOAD_PATH + "/" + generateUploadPath(name, directory);
        // Bound key size before requesting a presign and avoid storing the signed URL in Redis.
        if (path.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 512) {
            throw exception(FILE_PATH_INVALID);
        }
        FileClient client = fileConfigService.getMasterFileClient();
        String claimKey = adminUploadClaimKey(client.getId(), path);
        String uploadUrl = client.presignPutUrl(path, ADMIN_UPLOAD_TTL);
        String visitUrl = client.presignGetUrl(path, null);
        stringRedisTemplate.opsForValue().set(claimKey, name, ADMIN_UPLOAD_TTL);
        return new FilePresignedUrlRespVO().setConfigId(client.getId())
                .setPath(path).setUploadUrl(uploadUrl).setUrl(visitUrl);
    }

    @Override
    public Long registerAdminUpload(FileCreateReqVO req) {
        String path = req.getPath();
        FilePathUtils.validatePath(path);
        if (!path.startsWith(ADMIN_UPLOAD_PATH + "/tenants/" + owner() + "/")) {
            throw exception(FILE_ADMIN_UPLOAD_CLAIM_INVALID);
        }
        String key = adminUploadClaimKey(req.getConfigId(), path);
        String name = stringRedisTemplate.opsForValue().get(key);
        if (name == null) {
            throw exception(FILE_ADMIN_UPLOAD_CLAIM_INVALID);
        }
        // Only trusted issued config IDs and paths reach the storage client.
        FileClient client = fileConfigService.getFileClient(req.getConfigId());
        if (client == null) {
            throw exception(FILE_ADMIN_UPLOAD_CLAIM_INVALID);
        }
        Long size = client.getObjectSize(path);
        if (size == null || size <= 0 || size > MAX_ADMIN_DIRECT_UPLOAD_BYTES) {
            throw exception(FILE_ADMIN_UPLOAD_CLAIM_INVALID);
        }
        String url = HttpUtils.removeUrlQuery(client.presignGetUrl(path, null));
        String type = validateFileType(name);
        // Single registration even when two requests race on the same uploaded object.
        if (!name.equals(stringRedisTemplate.opsForValue().getAndDelete(key))) {
            throw exception(FILE_ADMIN_UPLOAD_CLAIM_INVALID);
        }
        FileDO file = new FileDO().setOwnerTenantId(owner()).setConfigId(client.getId()).setPath(path).setName(name)
                .setUrl(url).setType(type).setSize(size);
        fileMapper.insert(file);
        return file.getId();
    }

    private String adminUploadClaimKey(Long configId, String path) {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        if (userId == null || configId == null) {
            throw exception(FILE_ADMIN_UPLOAD_CLAIM_INVALID);
        }
        long tenantId = owner();
        return "infra:admin-upload:" + tenantId + ":" + userId + ":" + configId + ":" + DigestUtil.sha256Hex(path);
    }

    private static boolean isAdminUploadPath(String path) {
        return path != null && (path.equalsIgnoreCase(ADMIN_UPLOAD_PATH)
                || path.toLowerCase(Locale.ROOT).startsWith(ADMIN_UPLOAD_PATH + "/"));
    }

    @Override
    public String presignGetUrl(String url, Integer expirationSeconds) {
        FileClient fileClient = fileConfigService.getMasterFileClient();
        return fileClient.presignGetUrl(url, expirationSeconds);
    }

    @Override
    public List<String> presignGetUrlList(List<String> urls, Integer expirationSeconds) {
        if (CollUtil.isEmpty(urls)) {
            return Collections.emptyList();
        }
        FileClient fileClient = fileConfigService.getMasterFileClient();
        return convertList(urls, url -> fileClient.presignGetUrl(url, expirationSeconds));
    }


    private String validateFileType(String name) {
        String type = FileTypeUtils.getMineType(name);
        if (!isAllowedFileType(type, name)) {
            throw exception(FILE_TYPE_NOT_ALLOWED);
        }
        return type;
    }

    private static boolean isAllowedFileType(String type, String name) {
        return ALLOWED_FILE_TYPES.contains(type) || isAllowedBinaryFile(type, name);
    }

    private static boolean isAllowedBinaryFile(String type, String name) {
        if (ObjectUtil.notEqual(type, MimeTypes.OCTET_STREAM)) {
            return false;
        }
        String extension = FileUtil.extName(name);
        return StrUtil.isNotEmpty(extension) && ALLOWED_BINARY_EXTENSIONS.contains(extension.toLowerCase(Locale.ROOT));
    }

    @Override
    public FileDO getFile(Long id) {
        return validateFileExists(id);
    }

    @Override
    public void deleteFile(Long id) throws Exception {
        // 1.1 校验存在
        FileDO file = validateFileExists(id);
        // 1.2 校验路径合法性，避免误删文件存储器中的其他文件
        FilePathUtils.validatePath(file.getPath());

        // 2.1 从文件存储器中删除
        FileClient client = fileConfigService.getFileClient(file.getConfigId());
        Assert.notNull(client, "客户端({}) 不能为空", file.getConfigId());
        client.delete(file.getPath());

        // 2.2 删除记录
        fileMapper.deleteOwned(owner(), id);
    }

    @Override
    @SneakyThrows
    public void deleteFileList(List<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return;
        }
        long tenant = owner();
        Set<Long> distinct = new java.util.HashSet<>(ids);
        List<FileDO> files = fileMapper.selectOwned(tenant, distinct);
        if (files.size() != distinct.size()) {
            throw exception(FILE_NOT_EXISTS);
        }
        // 全部归属和路径校验先于任何存储操作，不部分删除混合归属的批次。
        files.forEach(file -> FilePathUtils.validatePath(file.getPath()));
        for (FileDO file : files) {
            FileClient client = fileConfigService.getFileClient(file.getConfigId());
            Assert.notNull(client, "客户端({}) 不能为空", file.getConfigId());
            client.delete(file.getPath());
            fileMapper.deleteOwned(tenant, file.getId());
        }
    }

    private FileDO validateFileExists(Long id) {
        FileDO fileDO = fileMapper.selectOwned(owner(), id);
        if (fileDO == null) {
            throw exception(FILE_NOT_EXISTS);
        }
        return fileDO;
    }

    @Override
    public byte[] getFileContent(Long configId, String path) throws Exception {
        // 1. 校验路径合法性
        FilePathUtils.validatePath(path);

        // 2.1 获取客户端
        FileClient client = fileConfigService.getFileClient(configId);
        Assert.notNull(client, "客户端({}) 不能为空", configId);
        // 2.2 获取文件内容
        return client.getContent(path);
    }

    @Override
    public InputStream getFileStream(Long configId, String path) throws Exception {
        // 1. 校验路径合法性
        FilePathUtils.validatePath(path);

        // 2.1 获取客户端
        FileClient client = fileConfigService.getFileClient(configId);
        if (client == null || !client.isPublicReadAllowed()) {
            return null;
        }
        // 2.2 打开文件流，由调用方关闭
        return client.getStream(path);
    }

    @Override
    public FileDO getFileByConfigIdAndPath(Long configId, String path) {
        return fileMapper.selectLatestByConfigIdAndPath(configId, path);
    }

}
