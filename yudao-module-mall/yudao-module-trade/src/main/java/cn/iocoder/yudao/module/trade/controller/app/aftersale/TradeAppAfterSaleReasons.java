package cn.iocoder.yudao.module.trade.controller.app.aftersale;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleWayEnum;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 按中文原文匹配售后配置，避免后台调整选项顺序时错配译文。
 */
public final class TradeAppAfterSaleReasons {

    private static final String OTHER = "Other";

    private TradeAppAfterSaleReasons() {
    }

    public static List<String> englishChoices(TradeConfigDO config, Integer way) {
        Map<String, String> labels = getEnglishLabels(config, way);
        LinkedHashSet<String> choices = new LinkedHashSet<>(labels.values());
        if (choices.remove(null) || choices.isEmpty()) {
            choices.add(OTHER);
        }
        return new ArrayList<>(choices);
    }

    public static String originalReason(TradeConfigDO config, Integer way, String chosen) {
        Map<String, String> labels = getEnglishLabels(config, way);
        for (Map.Entry<String, String> entry : labels.entrySet()) {
            if (Objects.equals(chosen, entry.getValue())) {
                return entry.getKey();
            }
        }
        return OTHER.equals(chosen) ? "其他" : chosen;
    }

    public static String englishReason(TradeConfigDO config, Integer way, String original) {
        Map<String, String> labels = getEnglishLabels(config, way);
        if (labels.containsKey(original)) {
            return StrUtil.blankToDefault(labels.get(original), OTHER);
        }
        return "其他".equals(original) ? OTHER : original;
    }

    private static Map<String, String> getEnglishLabels(TradeConfigDO config, Integer way) {
        if (config == null) {
            return Collections.emptyMap();
        }
        boolean refundOnly = AfterSaleWayEnum.REFUND.getWay().equals(way);
        List<String> reasons = refundOnly ? config.getAfterSaleRefundReasons() : config.getAfterSaleReturnReasons();
        if (reasons == null || reasons.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Map<String, Map<String, String>>> translations = config.getAfterSaleReasonTranslations();
        Map<String, Map<String, String>> english = translations == null ? null : translations.get(MallLanguage.ENGLISH);
        Map<String, String> localizedReasons = english == null ? null : english.get(refundOnly ? "refund" : "return");
        Map<String, String> labels = new LinkedHashMap<>();
        for (String reason : reasons) {
            labels.put(reason, MallLanguage.text(localizedReasons == null ? null
                    : Collections.singletonMap(MallLanguage.ENGLISH, localizedReasons), reason, reason));
        }
        return labels;
    }

}
