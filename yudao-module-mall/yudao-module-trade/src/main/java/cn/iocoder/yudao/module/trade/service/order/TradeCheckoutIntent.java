package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderCreateReqVO;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_CREATE_REQUEST_ID_INVALID;

final class TradeCheckoutIntent {

    private static final Pattern UUID_V4 = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}",
            Pattern.CASE_INSENSITIVE);

    private TradeCheckoutIntent() {}

    static String requireKey(String key) {
        if (key == null || key.length() != 36 || !UUID_V4.matcher(key).matches()) {
            throw exception(ORDER_CREATE_REQUEST_ID_INVALID);
        }
        return key.toLowerCase(Locale.ROOT);
    }

    // Versioned positional encoding. Retain line order: discount allocation can depend on it.
    static String fingerprint(AppTradeOrderCreateReqVO req) {
        return fingerprint(req, null);
    }

    static String fingerprint(AppTradeOrderCreateReqVO req, Long appId) {
        var lines = req.getItems().stream().map(item ->
                Arrays.asList(item.getSkuId(), item.getCount(), item.getCartId())).toList();
        // For express, address ID—not client-supplied name or mobile—controls the receiver.
        String canonical = JsonUtils.toJsonString(Arrays.asList(1, lines, req.getCouponId(), req.getPointStatus(),
                req.getDeliveryType(), req.getAddressId(),
                req.getSeckillActivityId(), req.getCombinationActivityId(), req.getCombinationHeadId(),
                req.getBargainRecordId(), req.getPointActivityId(), req.getRemark()));
        if (appId != null) {
            canonical = "mall:" + appId + ":" + canonical;
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Required SHA-256 algorithm missing", ex);
        }
    }
}
