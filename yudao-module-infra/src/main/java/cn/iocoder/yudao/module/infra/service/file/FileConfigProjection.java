package cn.iocoder.yudao.module.infra.service.file;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.config.FileConfigRespVO;
import cn.iocoder.yudao.module.infra.dal.dataobject.file.FileConfigDO;
import cn.iocoder.yudao.module.infra.framework.file.core.client.*;
import cn.iocoder.yudao.module.infra.framework.file.core.client.db.*;
import cn.iocoder.yudao.module.infra.framework.file.core.client.ftp.*;
import cn.iocoder.yudao.module.infra.framework.file.core.client.local.*;
import cn.iocoder.yudao.module.infra.framework.file.core.client.s3.*;
import cn.iocoder.yudao.module.infra.framework.file.core.client.sftp.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0;

/** 查询显式投影：新增存储类型/配置字段默认不可见。凭据只出现在服务端写入路径。 */
public final class FileConfigProjection {
    private FileConfigProjection() {}

    public static FileConfigRespVO view(FileConfigDO row) {
        if (row == null) {
            return null;
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        FileClientConfig config = row.getConfig();
        boolean configured = false;
        if (config instanceof DBFileClientConfig c) {
            meta.put("domain", publicAddress(c.getDomain()));
        } else if (config instanceof LocalFileClientConfig c) {
            meta.put("basePath", c.getBasePath());
            meta.put("domain", publicAddress(c.getDomain()));
        } else if (config instanceof FtpFileClientConfig c) {
            putRemoteMeta(meta, c.getHost(), c.getPort(), c.getDomain(), c.getBasePath());
            meta.put("mode", c.getMode());
            configured = complete(c.getUsername(), c.getPassword());
        } else if (config instanceof SftpFileClientConfig c) {
            putRemoteMeta(meta, c.getHost(), c.getPort(), c.getDomain(), c.getBasePath());
            configured = complete(c.getUsername(), c.getPassword());
        } else if (config instanceof S3FileClientConfig c) {
            meta.put("endpoint", publicAddress(c.getEndpoint()));
            meta.put("bucket", c.getBucket());
            meta.put("region", c.getRegion());
            meta.put("domain", publicAddress(c.getDomain()));
            meta.put("enablePathStyleAccess", c.getEnablePathStyleAccess());
            meta.put("enablePublicAccess", c.getEnablePublicAccess());
            configured = complete(c.getAccessKey(), c.getAccessSecret());
        }
        return new FileConfigRespVO().setId(row.getId()).setName(row.getName()).setRemark(row.getRemark())
                .setCreateTime(row.getCreateTime()).setMaster(row.getMaster()).setStorage(row.getStorage())
                .setConfig(meta).setCredentialsConfigured(configured);
    }

    // 存储端点和域名不是凭据容器；旧配置若嵌入身份或签名信息，读取时也不能回显。
    private static String publicAddress(String value) {
        return value == null || value.indexOf('@') < 0 && value.indexOf('?') < 0 && value.indexOf('#') < 0
                ? value : null;
    }

    static void validateAddresses(Map<String, Object> config) {
        for (String key : Set.of("host", "endpoint", "domain")) {
            if (config.get(key) instanceof String value && publicAddress(value) == null) {
                throw exception0(BAD_REQUEST.getCode(), "存储地址不能携带登录凭据或签名参数");
            }
        }
    }

    private static void putRemoteMeta(Map<String, Object> meta, String host, Integer port, String domain, String basePath) {
        meta.put("host", publicAddress(host));
        meta.put("port", port);
        meta.put("domain", publicAddress(domain));
        meta.put("basePath", basePath);
    }

    static Map<String, Object> merge(FileConfigDO old, Map<String, Object> submitted) {
        Map<String, Object> merged = new LinkedHashMap<>(submitted);
        FileClientConfig config = old.getConfig();
        if (config instanceof FtpFileClientConfig c) {
            mergePair(merged, "username", c.getUsername(), "password", c.getPassword(),
                    sameEndpoint(old, submitted, Set.of("host", "port")));
        } else if (config instanceof SftpFileClientConfig c) {
            mergePair(merged, "username", c.getUsername(), "password", c.getPassword(),
                    sameEndpoint(old, submitted, Set.of("host", "port")));
        } else if (config instanceof S3FileClientConfig c) {
            mergePair(merged, "accessKey", c.getAccessKey(), "accessSecret", c.getAccessSecret(),
                    sameEndpoint(old, submitted, Set.of("endpoint", "bucket", "region")));
        }
        return merged;
    }

    private static boolean sameEndpoint(FileConfigDO old, Map<String, Object> requested, Set<String> keys) {
        Map<String, Object> meta = view(old).getConfig();
        return keys.stream().allMatch(k -> Objects.equals(Objects.toString(meta.get(k), ""),
                Objects.toString(requested.get(k), "")));
    }

    private static boolean complete(String first, String second) {
        return StrUtil.isNotBlank(first) && StrUtil.isNotBlank(second);
    }

    private static void mergePair(Map<String, Object> dest, String keyA, String oldA, String keyB, String oldB,
                                  boolean sameEndpoint) {
        String a = Objects.toString(dest.get(keyA), ""), b = Objects.toString(dest.get(keyB), "");
        if (complete(a, b)) {
            return;
        }
        if (!sameEndpoint || StrUtil.isNotBlank(a) || StrUtil.isNotBlank(b)) {
            throw exception0(BAD_REQUEST.getCode(), "请完整填写新的存储登录凭据");
        }
        dest.put(keyA, oldA);
        dest.put(keyB, oldB);
    }
}
