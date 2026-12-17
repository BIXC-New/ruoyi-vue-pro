package cn.iocoder.yudao.module.system.framework.paid;

import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import com.google.common.net.InetAddresses;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

/** 只允许指定的直连反代覆盖 X-Real-IP，不从客户端可控的转发链获取 IP。 */
public final class TrustedClientIp {
    private TrustedClientIp() {}

    public static String resolve(HttpServletRequest request, Set<String> trusted, ErrorCode denied) {
        String ip = request == null ? null : request.getRemoteAddr();
        if (ip != null && trusted.contains(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || !InetAddresses.isInetAddress(ip)) {
            throw exception(denied);
        }
        return InetAddresses.toAddrString(InetAddresses.forString(ip));
    }
}
