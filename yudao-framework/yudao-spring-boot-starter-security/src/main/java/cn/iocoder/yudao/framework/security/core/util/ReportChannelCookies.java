package cn.iocoder.yudao.framework.security.core.util;

import cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi.Audience;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Set;

/** Report authority only exists on the individual in-process report engine, never the general API. */
public final class ReportChannelCookies {
    private ReportChannelCookies() {}
    public static String path(Audience a) {
        return switch (a) { case JIMU -> "/jmreport"; case BI -> "/drag"; case UREPORT -> "/ureport";
            default -> throw new IllegalArgumentException("Not a report"); };
    }
    public static String name(Audience a) {
        return "mx_report_" + a.name().toLowerCase(java.util.Locale.ROOT);
    }
    public static boolean loopback(String host) {
        return host != null && Set.of("localhost", "127.0.0.1", "::1", "[::1]").contains(host);
    }

    public static String read(HttpServletRequest r, Audience a) {
        Cookie[] cookies = r.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie c : cookies) if (name(a).equals(c.getName())) {
            return c.getValue();
        }
        return null;
    }

    public static boolean sameOrigin(HttpServletRequest r) {
        String site = r.getHeader("Sec-Fetch-Site");
        if (site != null && !("same-origin".equals(site) || "none".equals(site))) {
            return false;
        }
        String origin = r.getHeader("Origin");
        if (origin != null) {
            try {
                URI uri = URI.create(origin);
                int port = uri.getPort() == -1 ? ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80) : uri.getPort();
                return uri.getHost() != null && uri.getHost().equalsIgnoreCase(r.getServerName())
                        && uri.getScheme().equalsIgnoreCase(r.getScheme()) && port == r.getServerPort();
            } catch (RuntimeException invalid) {
                return false;
            }
        }
        // A same-site sibling must not be able to drive legacy GET actions with the ambient cookie.
        // Old browsers/proxies without Fetch Metadata AND Origin must fail closed.
        return "same-origin".equals(site);
    }
}
