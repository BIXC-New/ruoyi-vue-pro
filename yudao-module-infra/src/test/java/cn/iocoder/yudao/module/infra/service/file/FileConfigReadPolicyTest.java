package cn.iocoder.yudao.module.infra.service.file;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.infra.controller.admin.file.FileConfigController;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.config.FileConfigPageReqVO;
import cn.iocoder.yudao.module.infra.dal.dataobject.file.FileConfigDO;
import cn.iocoder.yudao.module.infra.framework.file.core.client.s3.S3FileClientConfig;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FileConfigReadPolicyTest {
    FileConfigDO config() {
        return new FileConfigDO().setStorage(20).setId(4L).setName("fixture").setConfig(new S3FileClientConfig()
                .setEndpoint("https://storage.invalid").setBucket("demo").setAccessKey("only-for-test-id").setAccessSecret("only-for-test-secret"));
    }
    @Test
    void controllerReadAndListReturnOnlyApprovedMetadata() {
        var api = new FileConfigController();
        var service = mock(FileConfigService.class);
        ReflectionTestUtils.setField(api, "fileConfigService", service);
        when(service.getFileConfig(4L)).thenReturn(config());
        when(service.getFileConfigPage(any())).thenReturn(new PageResult<>(List.of(config()),1L));
        for (var item : List.of(api.getFileConfig(4L).getData(),
                api.getFileConfigPage(new FileConfigPageReqVO()).getData().getList().get(0))) {
            String encoded = JsonUtils.toJsonString(item);
            assertTrue(item.isCredentialsConfigured());
            assertEquals("demo", item.getConfig().get("bucket"));
            assertFalse(encoded.contains("only-for-test"));
            assertFalse(encoded.contains("accessSecret"));
            assertFalse(encoded.contains("accessKey"));
        }
        for (var method : FileConfigController.class.getDeclaredMethods()) {
            if (!java.lang.reflect.Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            var annotation = method.getAnnotation(PreAuthorize.class);
            assertNotNull(annotation);
            assertTrue(annotation.value().contains("@platformAdminGuard.isPlatformAdmin()"));
        }
    }

    @Test
    void storedCredentialsAreNeverProjectedFromLegacyAddressFields() {
        var row = config();
        ((S3FileClientConfig) row.getConfig()).setEndpoint("https://fixture-user@storage.invalid")
                .setDomain("https://store.invalid?session=test-fixture");
        String result = JsonUtils.toJsonString(FileConfigProjection.view(row));
        assertFalse(result.contains("fixture-user"));
        assertFalse(result.contains("test-fixture"));
        assertThrows(cn.iocoder.yudao.framework.common.exception.ServiceException.class,
                () -> FileConfigProjection.validateAddresses(Map.of("domain", "https://store.invalid?session=test-fixture")));
    }

    @Test
    void editRetainsCredentialsOnlyForUnchangedDestinationAndRotatesAtomically() {
        var row = config();
        var data = new HashMap<>(FileConfigProjection.view(row).getConfig());
        var saved = FileConfigProjection.merge(row, data);
        assertEquals("only-for-test-secret", saved.get("accessSecret"));
        assertFalse(data.containsKey("accessSecret"));
        data.put("endpoint","https://other.invalid");
        assertThrows(cn.iocoder.yudao.framework.common.exception.ServiceException.class, () -> FileConfigProjection.merge(row,data));
        data.put("accessSecret","new-test-secret");
        assertThrows(cn.iocoder.yudao.framework.common.exception.ServiceException.class, () -> FileConfigProjection.merge(row,data));
        data.put("accessKey","new-test-id");
        assertEquals("new-test-secret", FileConfigProjection.merge(row,data).get("accessSecret"));
    }
}
