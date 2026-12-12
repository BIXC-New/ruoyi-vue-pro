package cn.iocoder.yudao.module.trade.service.price;

import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.promotion.api.coupon.CouponApi;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionTypeEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryMessages;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;

@Component
public class TradeAppCheckoutLocalizer {

    private static final Map<Integer, String> PROMOTION_NAMES;

    static {
        Map<Integer, String> names = new HashMap<>();
        names.put(PromotionTypeEnum.SECKILL_ACTIVITY.getType(), "Flash sale");
        names.put(PromotionTypeEnum.BARGAIN_ACTIVITY.getType(), "Bargain");
        names.put(PromotionTypeEnum.COMBINATION_ACTIVITY.getType(), "Group buy");
        names.put(PromotionTypeEnum.DISCOUNT_ACTIVITY.getType(), "Limited-time offer");
        names.put(PromotionTypeEnum.REWARD_ACTIVITY.getType(), "Spend and save");
        names.put(PromotionTypeEnum.MEMBER_LEVEL.getType(), "Member discount");
        names.put(PromotionTypeEnum.COUPON.getType(), "Coupon");
        names.put(PromotionTypeEnum.POINT.getType(), "Reward points");
        PROMOTION_NAMES = Collections.unmodifiableMap(names);
    }

    @Resource
    private CouponApi couponApi;

    public void localize(TradePriceCalculateRespBO checkout, Long userId) {
        if (MallLanguage.CHINESE.equals(MallLanguage.current())) {
            return;
        }
        checkout.setLocalDeliveryUnavailableReason(LocalDeliveryMessages.localize(checkout.getLocalDeliveryUnavailableReason()));
        Map<Long, String> couponNames = Collections.emptyMap();
        if (checkout.getCoupons() != null && !checkout.getCoupons().isEmpty()) {
            couponNames = couponApi.getAppCouponNames(
                    convertSet(checkout.getCoupons(), TradePriceCalculateRespBO.Coupon::getId), userId);
            for (TradePriceCalculateRespBO.Coupon coupon : checkout.getCoupons()) {
                coupon.setName(couponNames.getOrDefault(coupon.getId(), "Coupon"));
                if (MallLanguage.ENGLISH.equals(MallLanguage.current())) {
                    coupon.setMismatchReason(coupon.getEnglishMismatchReason());
                }
            }
        }
        if (checkout.getPromotions() != null) {
            for (TradePriceCalculateRespBO.Promotion promotion : checkout.getPromotions()) {
                localizePromotion(promotion, couponNames);
            }
        }
    }

    private void localizePromotion(TradePriceCalculateRespBO.Promotion promotion, Map<Long, String> couponNames) {
        String defaultName = PROMOTION_NAMES.getOrDefault(promotion.getType(), "Promotion");
        if (PromotionTypeEnum.COUPON.getType().equals(promotion.getType())) {
            promotion.setName(couponNames.getOrDefault(promotion.getId(), defaultName));
        } else {
            promotion.setName(MallLanguage.text(promotion.getTranslations(), "name", promotion.getName(), defaultName));
        }
        String englishDescription = promotion.getEnglishDescription();
        if (englishDescription == null || englishDescription.isEmpty()) {
            englishDescription = Boolean.TRUE.equals(promotion.getMatch())
                    ? String.format(Locale.ROOT, "Save CNY %,.2f", promotion.getDiscountPrice() / 100D)
                    : "The order does not meet the offer requirements.";
        }
        promotion.setDescription(englishDescription);
    }

}
