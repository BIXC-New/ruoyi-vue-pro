package cn.iocoder.yudao.module.promotion.util;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.product.util.MallLanguage;

import java.util.Map;

/**
 * 商城装修按语言保存完整配置，未配置的新语言沿用原页面。
 */
public final class DiyTranslations {

    private DiyTranslations() {
    }

    public static String property(Map<String, Map<String, String>> translations, String original) {
        return MallLanguage.text(translations, "property",
                MallLanguage.ENGLISH.equals(MallLanguage.current()) ? null : original, "{}");
    }

    public static boolean isValidPropertyUpdate(String original, Map<String, Map<String, String>> translations) {
        if (original == null && translations == null) {
            return false;
        }
        if (original != null && !isJsonObject(original)) {
            return false;
        }
        return translations == null || translations.values().stream().allMatch(fields ->
                fields != null && (!fields.containsKey("property") || isJsonObject(fields.get("property"))));
    }

    private static boolean isJsonObject(String property) {
        return JsonUtils.parseObjectQuietly(property, Map.class) != null;
    }

}
