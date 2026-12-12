package cn.iocoder.yudao.module.product.util;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.support.RequestContextUtils;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * App 商城语言协商和译文回退规则。
 */
public final class MallLanguage {

    public static final String ENGLISH = "en";
    public static final String CHINESE = "zh-CN";

    public static final String SUPPORTED_PATTERN = "zh-CN|en|ja|fr";
    private static final Pattern SUPPORTED = Pattern.compile(SUPPORTED_PATTERN);

    public static final String OVERRIDE_HEADER = "X-Mall-Language";

    private static final String REQUEST_LOCALE = MallLanguage.class.getName() + ".locale";
    private static final Pattern HAN = Pattern.compile("\\p{IsHan}");

    private MallLanguage() {
    }

    public static String current() {
        HttpServletRequest request = WebFrameworkUtils.getRequest();
        if (request == null) {
            return CHINESE;
        }
        String locale = (String) request.getAttribute(REQUEST_LOCALE);
        if (locale == null) {
            locale = request.getHeader(OVERRIDE_HEADER);
            if (!isSupported(locale)) {
                WebApplicationContext context = RequestContextUtils.findWebApplicationContext(request);
                DefaultLocaleProvider provider = context == null ? null
                        : context.getBeanProvider(DefaultLocaleProvider.class).getIfAvailable();
                locale = provider == null ? null : provider.getDefaultLocale();
            }
            if (!isSupported(locale)) {
                locale = resolve(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
            }
            request.setAttribute(REQUEST_LOCALE, locale);
        }
        return locale;
    }

    public static boolean isSupported(String locale) {
        return locale != null && SUPPORTED.matcher(locale).matches();
    }

    public interface DefaultLocaleProvider {

        String getDefaultLocale();

    }

    static String resolve(String header) {
        if (StrUtil.isBlank(header)) {
            return CHINESE;
        }
        try {
            for (Locale.LanguageRange range : Locale.LanguageRange.parse(header)) {
                if (range.getWeight() == 0) {
                    break;
                }
                String language = Locale.forLanguageTag(range.getRange()).getLanguage();
                if ("zh".equals(language)) {
                    return CHINESE;
                }
                if (isSupported(language)) {
                    return language;
                }
            }
        } catch (IllegalArgumentException ignored) {
            // 旧客户端或无效请求头沿用商城默认语言。
        }
        return CHINESE;
    }

    public static String text(Map<String, Map<String, String>> translations, String field, String original) {
        return text(translations, field, original, null);
    }

    public static String text(Map<String, Map<String, String>> translations, String field, String original,
                              String fallback) {
        return text(current(), translations, field, original, fallback);
    }

    public static String text(String language, Map<String, Map<String, String>> translations, String field,
                              String original) {
        return text(language, translations, field, original, null);
    }

    public static String text(String language, Map<String, Map<String, String>> translations, String field,
                              String original, String fallback) {
        if (CHINESE.equals(language)) {
            return original;
        }
        Map<String, String> fields = translations == null ? null : translations.get(language);
        String translated = fields == null ? null : fields.get(field);
        if (StrUtil.isNotBlank(translated)) {
            return translated;
        }
        if (StrUtil.isNotBlank(original) && (!ENGLISH.equals(language) || !HAN.matcher(original).find())) {
            return original;
        }
        return fallback;
    }

    public static String productName(Map<String, Map<String, String>> translations, String original, Long id) {
        return productName(current(), translations, original, id);
    }

    public static String productName(String language, Map<String, Map<String, String>> translations, String original,
                                     Long id) {
        return text(language, translations, "name", original, "Product #" + id);
    }

    public static String propertyName(Map<String, Map<String, String>> translations, String original, Long id) {
        return text(translations, "name", original, "Option #" + id);
    }

    public static String valueName(Map<String, Map<String, String>> translations, String original, Long id) {
        return text(translations, "name", original, "Value #" + id);
    }
}
