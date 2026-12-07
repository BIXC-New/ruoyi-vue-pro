package cn.iocoder.yudao.module.trade.framework.delivery.core.local;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.product.util.MallLanguage;

import java.util.Map;

import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_LOCAL_PRICE_CHANGED;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_LOCAL_UNAVAILABLE;
import static java.util.Map.entry;

/**
 * 同城配送 App 提示的译文。商家操作和第三方配送请求仍使用原有信息。
 */
public final class LocalDeliveryMessages {

    private static final String UNAVAILABLE_PREFIX = "同城配送不可用：";
    private static final String UNAVAILABLE_EN = "Local delivery is unavailable.";
    private static final Map<String, String> ENGLISH = Map.ofEntries(
            entry("订单中有商品不支持同城配送", "One or more items do not support local delivery."),
            entry("缺少商品或位置信息", "Product or location information is missing."),
            entry("当前位置无效", "Your current location is invalid."),
            entry("商品未启用同城配送", "Local delivery is unavailable for this item."),
            entry("请选择收货地址", "Select a shipping address."),
            entry("所选商品需要从不同门店发货，请分开下单", "These items ship from different stores. Check them out separately."),
            entry("收货地址无法定位，请完善详细地址", "The shipping address could not be located. Add more address details."),
            entry("发货门店暂未启用可用的服务商", "The store has no local courier available."),
            entry("发货门店坐标无效", "The store location is unavailable."),
            entry("请选择已启用同城配送的发货门店", "The item has no store that offers local delivery."),
            entry("服务商暂无法配送该地址", "The courier cannot deliver to this address."),
            entry("服务商询价暂不可用，请重试", "The delivery estimate is temporarily unavailable. Try again."),
            entry("骑手尚未确认送达", "The courier has yet to confirm delivery."),
            entry("收货地址与发货门店不在同一城市", "The shipping address is in a different city from the store."),
            entry("收货地址不在门店配送区县内", "The shipping address is outside the store's delivery area."),
            entry("收货地址超出门店配送距离", "The shipping address is outside the store's delivery range."),
            entry("无法确定当前位置的配送范围，请在结算时选择收货地址",
                    "Delivery cannot be confirmed for your current location. Choose a shipping address at checkout."),
            entry("当前位置在门店配送范围内，结算时将再次核验",
                    "Your location is within delivery range. Availability will be checked again at checkout.")
    );

    private LocalDeliveryMessages() {
    }

    public static String localize(String message) {
        if (message == null || !MallLanguage.ENGLISH.equals(MallLanguage.current())) {
            return message;
        }
        return translateAvailability(message);
    }

    public static ServiceException localizeException(ServiceException exception) {
        if (!MallLanguage.ENGLISH.equals(MallLanguage.current())) {
            return exception;
        }
        if (DELIVERY_LOCAL_UNAVAILABLE.getCode().equals(exception.getCode())) {
            return exception.setMessage(translateAvailability(exception.getMessage()));
        }
        if (DELIVERY_LOCAL_PRICE_CHANGED.getCode().equals(exception.getCode())) {
            return exception.setMessage("The local delivery fee has changed. Review your order again.");
        }
        return exception;
    }

    private static String translateAvailability(String message) {
        if (message == null) {
            return UNAVAILABLE_EN;
        }
        String reason = message;
        while (reason.startsWith(UNAVAILABLE_PREFIX)) {
            reason = reason.substring(UNAVAILABLE_PREFIX.length());
        }
        return ENGLISH.getOrDefault(reason, UNAVAILABLE_EN);
    }

}
