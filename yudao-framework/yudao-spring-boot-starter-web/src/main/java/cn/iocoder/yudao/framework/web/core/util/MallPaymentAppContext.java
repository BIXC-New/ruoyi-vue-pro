package cn.iocoder.yudao.framework.web.core.util;

import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import jakarta.servlet.http.HttpServletRequest;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

/** Only the verified storefront interceptor may bind this context. A raw header is not an identity. */
public final class MallPaymentAppContext {
    private static final String VERIFIED = MallPaymentAppContext.class.getName();

    private MallPaymentAppContext() {}

    public static void bind(HttpServletRequest request, long storefrontId) {
        request.setAttribute(VERIFIED, storefrontId);
    }

    public static Long current() {
        var request = ServletUtils.getRequest();
        if (request == null) {
            return null;
        }
        Object verified = request.getAttribute(VERIFIED);
        if (verified instanceof Long id) {
            return id;
        }
        if (request.getHeader(MallAppWechatCompatibility.HEADER) != null) {
            throw exception(FORBIDDEN);
        }
        return null;
    }
}
