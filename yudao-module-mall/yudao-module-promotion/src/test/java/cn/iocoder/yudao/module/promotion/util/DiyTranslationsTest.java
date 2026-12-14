package cn.iocoder.yudao.module.promotion.util;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DiyTranslationsTest {
    private static final String SOURCE = """
            {"tabBar":{"theme":"dark","items":[{"text":"我的","url":"user"}]},
             "components":[{"id":"TitleBar","property":{"title":"常用服务"}},
             {"id":"MenuGrid","property":{"list":[
             {"url":"help?q=1","title":"收藏","iconUrl":"new.svg","badge":{"text":"新","show":false}},
             {"url":"help?q=2","title":"反馈"}]}}]}
            """;
    private static final String TRANSLATED = """
            {"tabBar":{"theme":"red","items":[{"text":"Profile","url":"user"}]},
             "components":[{"id":"TitleBar","property":{"title":"Services"}},
             {"id":"MenuGrid","property":{"list":[
             {"url":"help?q=2","title":"   "},
             {"url":"help?q=1","title":"Favorites","iconUrl":"old.svg","badge":{"text":"New","show":true}},
             {"url":"different","title":"Ignore"}]}}]}
            """;

    private void locale(String code) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(MallLanguage.OVERRIDE_HEADER, code);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void missingEnglishKeepsCompleteOriginal() {
        locale("en");
        assertEquals(SOURCE, DiyTranslations.property(null, SOURCE));
        assertEquals(SOURCE, DiyTranslations.property(Map.of("en", Map.of("name", "Profile")), SOURCE));
    }

    @Test
    void translatedLabelsFollowUrlsAndOriginalStructure() {
        var translations = Map.of("en", Map.of("property", TRANSLATED));
        locale("en");
        String expected = SOURCE.replace("常用服务", "Services").replace("我的", "Profile")
                .replace("收藏", "Favorites").replace("新", "New");
        assertEquals(JsonUtils.parseObject(expected, Map.class),
                JsonUtils.parseObject(DiyTranslations.property(translations, SOURCE), Map.class));
        locale("zh-CN");
        assertEquals(SOURCE, DiyTranslations.property(translations, SOURCE));
    }
}
