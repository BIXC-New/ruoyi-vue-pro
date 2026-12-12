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

    private static final String other() {
        return switch (MallLanguage.current()) {
            case "ja" -> "その他";
            case "fr" -> "Autre";
            default -> "Other";
        };
    }

    private TradeAppAfterSaleReasons() {
    }

    public static List<String> localizedChoices(TradeConfigDO config, Integer way) {
        Map<String, String> labels = getLabels(config, way);
        LinkedHashSet<String> choices = new LinkedHashSet<>(labels.values());
        if (choices.remove(null) || choices.isEmpty()) {
            choices.add(other());
        }
        return new ArrayList<>(choices);
    }

    public static String originalReason(TradeConfigDO config, Integer way, String chosen) {
        Map<String, String> labels = getLabels(config, way);
        for (Map.Entry<String, String> entry : labels.entrySet()) {
            if (Objects.equals(chosen, entry.getValue())) {
                return entry.getKey();
            }
        }
        return other().equals(chosen) ? "其他" : chosen;
    }

    public static String localizedReason(TradeConfigDO config, Integer way, String original) {
        Map<String, String> labels = getLabels(config, way);
        if (labels.containsKey(original)) {
            return StrUtil.blankToDefault(labels.get(original), other());
        }
        return "其他".equals(original) ? other() : original;
    }

    private static Map<String, String> getLabels(TradeConfigDO config, Integer way) {
        if (config == null) {
            return Collections.emptyMap();
        }
        boolean refundOnly = AfterSaleWayEnum.REFUND.getWay().equals(way);
        List<String> reasons = refundOnly ? config.getAfterSaleRefundReasons() : config.getAfterSaleReturnReasons();
        if (reasons == null || reasons.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Map<String, Map<String, String>>> translations = config.getAfterSaleReasonTranslations();
        Map<String, Map<String, String>> localized = translations == null ? null : translations.get(MallLanguage.current());
        Map<String, String> localizedReasons = localized == null ? null : localized.get(refundOnly ? "refund" : "return");
        Map<String, String> labels = new LinkedHashMap<>();
        for (String reason : reasons) {
            labels.put(reason, MallLanguage.text(localizedReasons == null ? null
                    : Collections.singletonMap(MallLanguage.current(), localizedReasons), reason, reason));
        }
        return labels;
    }

}
