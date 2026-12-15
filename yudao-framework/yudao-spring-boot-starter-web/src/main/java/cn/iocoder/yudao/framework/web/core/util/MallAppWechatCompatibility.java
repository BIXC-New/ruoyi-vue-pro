package cn.iocoder.yudao.framework.web.core.util;

import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import jakarta.servlet.http.HttpServletRequest;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

/** Pending isolation, opt-in storefront requests are not allowed to invoke tenant-wide WeChat credentials. */
public final class MallAppWechatCompatibility {

    public static final String HEADER = "X-Mall-App";
    public static final ErrorCode WECHAT_APP_NOT_READY = new ErrorCode(1_004_003_008,
            "此商城应用暂未开通对应微信功能，请改用其他可用方式");

    private MallAppWechatCompatibility() {
    }

    public static void requireLegacy(boolean wechatOperation) {
        requireLegacy(ServletUtils.getRequest(), wechatOperation);
    }

    static void requireLegacy(HttpServletRequest request, boolean wechatOperation) {
        // Presence is sufficient to reject. We never treat an unknown, disabled or blank key as legacy.
        if (wechatOperation && request != null && request.getHeader(HEADER) != null) {
            throw exception(WECHAT_APP_NOT_READY);
        }
    }
}
