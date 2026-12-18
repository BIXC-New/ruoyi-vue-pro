package cn.iocoder.yudao.module.promotion.service.diy;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.api.file.dto.FileResourceRespDTO;
import cn.iocoder.yudao.module.promotion.controller.admin.diy.vo.DiyImportRespVO;
import cn.iocoder.yudao.module.promotion.controller.admin.diy.vo.page.DiyPagePropertyUpdateRequestVO;
import cn.iocoder.yudao.module.promotion.controller.admin.diy.vo.template.DiyTemplateCreateReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyPageDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyTemplateDO;
import cn.iocoder.yudao.module.promotion.enums.diy.DiyPageEnum;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.DIY_IMPORT_INVALID;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DiyPackageRoundTripTest {

    private static final String IMAGE = "https://fixture.invalid/photo.png";
    private static final String LARGE_IMAGE = IMAGE + "?size=large";
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j5M8AAAAASUVORK5CYII=");

    @Test
    void exportsAndReimportsNestedTemplateImagesWithoutChangingLayout() throws Exception {
        DiyTemplateService templates = mock(DiyTemplateService.class);
        DiyPageService pages = mock(DiyPageService.class);
        FileApi files = mock(FileApi.class);
        TransactionTemplate transactions = mock(TransactionTemplate.class);

        DiyTemplateDO template = new DiyTemplateDO().setId(1L).setName("旧模板")
                .setPreviewPicUrls(List.of(IMAGE))
                .setProperty("{\"tabBar\":{\"theme\":\"blackGold\"}}");
        DiyPageDO oldHome = new DiyPageDO().setName(DiyPageEnum.INDEX.getName()).setProperty("""
                {"components":[{"id":"ImageBar","property":{"imgUrl":"%s","note":"素材：%s","enabled":true,"level":2}}],
                 "page":{"title":"首页","optional":null}}
                """.formatted(LARGE_IMAGE, IMAGE));
        DiyPageDO oldUser = new DiyPageDO().setName(DiyPageEnum.MY.getName()).setProperty("""
                {"components":[{"id":"ImageBar","property":{"imgUrl":"%s"}}]}
                """.formatted(IMAGE));
        when(templates.getDiyTemplate(1L)).thenReturn(template);
        when(pages.getDiyPageByTemplateId(1L)).thenReturn(List.of(oldHome, oldUser));
        when(files.getImageResources(Set.of(IMAGE, LARGE_IMAGE)))
                .thenReturn(List.of(image(IMAGE), image(LARGE_IMAGE)));

        DiyExportService exporter = new DiyExportService();
        ReflectionTestUtils.setField(exporter, "templateService", templates);
        ReflectionTestUtils.setField(exporter, "pageService", pages);
        ReflectionTestUtils.setField(exporter, "fileApi", files);
        byte[] archive = exporter.exportTemplate(1L);
        DiyPackageReader.Contents contents = DiyPackageReader.read(new ByteArrayInputStream(archive));
        assertEquals(DiyPackageReader.VERSION, contents.manifest().path("version").asInt());
        assertEquals("asset://assets/0.png", contents.manifest().path("previewPicUrls").path(0).asText());
        assertEquals("asset://assets/1.png", homeImage(contents.manifest().path("home")));
        assertEquals(Set.of("assets/0.png", "assets/1.png"), contents.images().keySet());
        assertArrayEquals(PNG, contents.images().get("assets/1.png"));
        assertEquals(LARGE_IMAGE, homeImage(JsonUtils.parseTree(oldHome.getProperty())));

        when(templates.createDiyTemplate(any(DiyTemplateCreateReqVO.class))).thenReturn(2L);
        when(pages.getDiyPageByTemplateId(2L)).thenReturn(List.of(
                new DiyPageDO().setId(21L).setName(DiyPageEnum.INDEX.getName()),
                new DiyPageDO().setId(22L).setName(DiyPageEnum.MY.getName())));
        when(files.createFile(any(byte[].class), anyString(), anyString(), ArgumentMatchers.isNull()))
                .thenReturn("https://fixture.invalid/moved/0.png", "https://fixture.invalid/moved/1.png");
        when(transactions.execute(ArgumentMatchers.<TransactionCallback<Long>>any()))
                .thenAnswer(call -> call.<TransactionCallback<Long>>getArgument(0)
                        .doInTransaction(mock(TransactionStatus.class)));

        DiyImportService importer = new DiyImportService();
        ReflectionTestUtils.setField(importer, "templateService", templates);
        ReflectionTestUtils.setField(importer, "pageService", pages);
        ReflectionTestUtils.setField(importer, "fileApi", files);
        ReflectionTestUtils.setField(importer, "transactionTemplate", transactions);
        DiyImportRespVO response = importer.importPackage(
                new MockMultipartFile("file", "template.zip", "application/zip", archive),
                "新模板", true);

        assertEquals(2L, response.getId());
        assertEquals(2, response.getAssets().size());
        ArgumentCaptor<DiyPagePropertyUpdateRequestVO> updates =
                ArgumentCaptor.forClass(DiyPagePropertyUpdateRequestVO.class);
        verify(pages, times(2)).updateDiyPageProperty(updates.capture());
        JsonNode home = JsonUtils.parseTree(updates.getAllValues().get(0).getProperty());
        JsonNode user = JsonUtils.parseTree(updates.getAllValues().get(1).getProperty());
        assertEquals("https://fixture.invalid/moved/1.png", homeImage(home));
        assertEquals("https://fixture.invalid/moved/0.png", homeImage(user));
        JsonNode props = home.path("components").path(0).path("property");
        assertEquals("素材：https://fixture.invalid/moved/0.png", props.path("note").asText());
        assertEquals(2, props.path("level").asInt());
        assertTrue(props.path("enabled").asBoolean());
        assertEquals(JsonUtils.parseTree(oldHome.getProperty()).path("page"), home.path("page"));
    }

    @Test
    void unresolvedImageKeepsBusinessErrorAndDoesNotModifySource() {
        String source = "{\"home\":[\"asset://assets/known.png\",\"asset://assets/missing.png\"]}";
        JsonNode manifest = JsonUtils.parseTree(source.getBytes(StandardCharsets.UTF_8));
        ServiceException error = assertThrows(ServiceException.class, () -> DiyImportService.rewrite(manifest,
                Map.of("assets/known.png", "https://fixture.invalid/known.png")));
        assertEquals(DIY_IMPORT_INVALID.getCode(), error.getCode());
        assertEquals(JsonUtils.parseTree(source), manifest);
    }

    private static String homeImage(JsonNode page) {
        return page.path("components").path(0).path("property").path("imgUrl").asText();
    }

    private static FileResourceRespDTO image(String url) {
        return new FileResourceRespDTO().setUrl(url).setName("test.png").setType("image/png").setContent(PNG);
    }

}
