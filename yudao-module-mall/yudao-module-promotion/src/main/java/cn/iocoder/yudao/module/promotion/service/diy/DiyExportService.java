package cn.iocoder.yudao.module.promotion.service.diy;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.api.file.dto.FileResourceRespDTO;
import cn.iocoder.yudao.module.infra.framework.file.core.utils.FileTypeUtils;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyPageDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyTemplateDO;
import cn.iocoder.yudao.module.promotion.enums.diy.DiyPageEnum;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.DIY_EXPORT_INVALID;
import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.DIY_TEMPLATE_NOT_EXISTS;

@Service
public class DiyExportService {

    private static final Pattern URL = Pattern.compile("https?://[^\\s\"'<> )]+");

    @Resource
    private DiyTemplateService templateService;
    @Resource
    private DiyPageService pageService;
    @Resource
    private FileApi fileApi;

    public byte[] exportTemplate(Long id) throws Exception {
        DiyTemplateDO template = templateService.getDiyTemplate(id);
        if (template == null) {
            throw exception(DIY_TEMPLATE_NOT_EXISTS);
        }
        ObjectNode manifest = JsonNodeFactory.instance.objectNode();
        manifest.put("version", DiyPackageReader.VERSION).put("kind", "template").put("name", template.getName());
        manifest.put("remark", template.getRemark());
        manifest.set("previewPicUrls", JsonUtils.parseTree(JsonUtils.toJsonString(template.getPreviewPicUrls())));
        JsonNode basic = JsonUtils.parseTree(template.getProperty());
        manifest.set("property", basic == null || basic.isNull() ? JsonNodeFactory.instance.objectNode() : basic);
        for (DiyPageDO page : pageService.getDiyPageByTemplateId(id)) {
            if (DiyPageEnum.INDEX.getName().equals(page.getName())) {
                manifest.set("home", JsonUtils.parseTree(page.getProperty()));
            }
            if (DiyPageEnum.MY.getName().equals(page.getName())) {
                manifest.set("user", JsonUtils.parseTree(page.getProperty()));
            }
        }
        if (JsonUtils.toJsonString(manifest).getBytes(StandardCharsets.UTF_8).length > DiyPackageReader.MAX_MANIFEST_BYTES) {
            throw exception(DIY_EXPORT_INVALID, "装修配置超过 1MB");
        }
        Set<String> urls = new LinkedHashSet<>();
        collect(manifest, urls);
        List<FileResourceRespDTO> resources;
        try {
            resources = fileApi.getImageResources(urls);
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw exception(DIY_EXPORT_INVALID, "图片资源读取失败，请检查文件管理中的素材");
        }
        Map<String, String> replacements = new LinkedHashMap<>();
        Map<String, byte[]> assets = new LinkedHashMap<>();
        for (FileResourceRespDTO resource : resources) {
            String suffix = FileTypeUtils.getExtension(resource.getType());
            String extension = suffix == null ? "" : suffix.replaceFirst("^\\.", "");
            if (!DiyPackageReader.supportsImageExtension(extension)) {
                throw exception(DIY_EXPORT_INVALID, "包含当前导入器不支持的图片格式：" + resource.getName());
            }
            String path = "assets/" + assets.size() + "." + extension;
            assets.put(path, resource.getContent());
            replacements.put(resource.getUrl(), "asset://" + path);
        }
        // 按长地址优先只排序一次，避免一个地址是另一个地址的前缀。
        List<Map.Entry<String, String>> orderedReplacements = replacements.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<String, String> entry) -> entry.getKey().length())
                        .reversed()).toList();
        ObjectNode resolved = (ObjectNode) DiyPackageTextRewriter.rewrite(manifest,
                text -> replaceUrls(text, orderedReplacements));
        ArrayNode external = resolved.putArray("externalAssets");
        urls.stream().filter(url -> !replacements.containsKey(url)).forEach(external::add);
        byte[] json = JsonUtils.toJsonString(resolved).getBytes(StandardCharsets.UTF_8);
        if (json.length > DiyPackageReader.MAX_MANIFEST_BYTES) {
            throw exception(DIY_EXPORT_INVALID, "装修配置超过 1MB");
        }
        // 同一读取器验证导出包，确保可再次导入，且已有 SVG 也遵循导入安全规则。
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            write(zip, DiyPackageReader.MANIFEST_NAME, json);
            for (Map.Entry<String, byte[]> asset : assets.entrySet()) {
                write(zip, asset.getKey(), asset.getValue());
            }
        }
        if (bytes.size() > DiyPackageReader.MAX_ZIP_BYTES) {
            throw exception(DIY_EXPORT_INVALID, "ZIP 超过可导入的 10MB 限制");
        }
        byte[] archive = bytes.toByteArray();
        DiyPackageReader.read(new ByteArrayInputStream(archive));
        return archive;
    }

    private void write(ZipOutputStream zip, String path, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(data);
        zip.closeEntry();
    }

    private void collect(JsonNode node, Set<String> urls) {
        if (node.isContainerNode()) {
            node.forEach(child -> collect(child, urls));
            return;
        }
        if (node.isTextual()) {
            String text = node.asText();
            Matcher matcher = URL.matcher(text);
            while (matcher.find()) {
                urls.add(matcher.group());
            }
            if (urls.size() > 2000) {
                throw exception(DIY_EXPORT_INVALID, "资源引用超过 2000 个");
            }
        }
    }

    private static String replaceUrls(String text, List<Map.Entry<String, String>> replacements) {
        for (Map.Entry<String, String> entry : replacements) {
            text = text.replace(entry.getKey(), entry.getValue());
        }
        return text;
    }

}
