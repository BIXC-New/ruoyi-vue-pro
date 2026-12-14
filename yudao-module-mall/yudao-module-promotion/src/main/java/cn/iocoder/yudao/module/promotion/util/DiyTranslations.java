package cn.iocoder.yudao.module.promotion.util;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.product.util.MallLanguage;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商城装修按语言保存完整配置，未配置的新语言沿用原页面。
 */
public final class DiyTranslations {

    private DiyTranslations() {
    }

    // 与管理端 diy/text.ts 保持一致，只采纳文案；主题、链接、图片、开关及排列始终取当前原文配置。
    private static final Set<String> TEXT = Set.of("title", "subtitle", "name", "description", "text", "placeholder");
    private static final Set<String> SKIP = Set.of("style", "_local", "theme");

    public static String property(Map<String, Map<String, String>> translations, String original) {
        String locale = MallLanguage.current();
        Map<String, String> fields = translations == null ? null : translations.get(locale);
        String translated = fields == null ? null : fields.get("property");
        if (MallLanguage.CHINESE.equals(locale) || translated == null || !isJsonObject(translated)) {
            return original;
        }
        if (original == null || !isJsonObject(original)) {
            return translated; // 兼容只有目标语言的历史页面
        }
        Map<?, ?> base = JsonUtils.parseObject(original, Map.class);
        overlay(base, JsonUtils.parseObject(translated, Map.class));
        return JsonUtils.toJsonString(base);
    }

    @SuppressWarnings("unchecked")
    private static void overlay(Object base, Object translated) {
        if (base instanceof Map<?, ?> original && translated instanceof Map<?, ?> values) {
            for (var field : original.entrySet()) {
                String key = (String) field.getKey();
                Object value = values.get(key);
                if (value == null || SKIP.contains(key)) {
                    continue;
                }
                if (field.getValue() instanceof String && TEXT.contains(key) && value instanceof String text) {
                    if (!text.isBlank()) {
                        ((Map<String, Object>) original).put(key, text);
                    }
                } else {
                    overlay(field.getValue(), value);
                }
            }
        } else if (base instanceof List<?> items && translated instanceof List<?> values) {
            // 同一组件或相同链接按出现次序匹配，不跨不同目标复用标签。
            Map<String, ArrayDeque<Object>> pool = new HashMap<>();
            for (Object entry : values) {
                if (entry != null) {
                    pool.computeIfAbsent(identity(entry), k -> new ArrayDeque<>()).add(entry);
                }
            }
            for (Object item : items) {
                var matches = pool.get(identity(item));
                if (matches != null && !matches.isEmpty()) {
                    overlay(item, matches.remove());
                }
            }
        }
    }

    private static String identity(Object value) {
        if (value instanceof Map<?, ?> item) {
            if (item.get("url") instanceof String url && !url.isEmpty()) {
                return "url:" + url;
            }
            if (item.get("id") != null) {
                return "id:" + item.get("id");
            }
        }
        return "";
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
