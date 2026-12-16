package cn.iocoder.yudao.module.pay.service.order;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.web.core.util.MallAppWechatCompatibility.WECHAT_APP_NOT_READY;

/** Explicit merchant and mini-program pins only. Never use tenant-wide defaults. */
@Component
public class MallWechatPayment {
    private final JdbcTemplate jdbc;
    private final Environment env;
    private static final String SESSION = "yudao.pay.mall-wechat.session.";
    private final URI endpoint;
    private final HttpClient http;
    private final Duration timeout;

    public MallWechatPayment(JdbcTemplate jdbc, Environment env) {
        this.jdbc = jdbc;
        this.env = env;
        endpoint = trustedEndpoint(env.getProperty(SESSION + "url"));
        timeout = duration("request-timeout-ms", 10000);
        var connect = duration("connect-timeout-ms", 5000);
        http = endpoint == null || connect == null || timeout == null ? null : HttpClient.newBuilder()
                .connectTimeout(connect).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private Duration duration(String property, int maximum) {
        try {
            int millis = Integer.parseInt(env.getProperty(SESSION + property));
            return Duration.ofMillis(Math.min(maximum, Math.max(500, millis)));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static URI trustedEndpoint(String value) {
        if (StrUtil.isBlank(value)) return null;
        var policy = new java.util.Properties();
        try (var stream = MallWechatPayment.class.getResourceAsStream("/mall-wechat-session-policy.properties")) {
            if (stream == null) return null;
            policy.load(stream);
            URI uri = URI.create(value);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null
                    || !uri.getHost().equals(policy.getProperty("host"))
                    || !uri.getHost().equals(uri.getRawAuthority())
                    || !uri.getRawPath().equals(policy.getProperty("path"))
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
            return uri;
        } catch (java.io.IOException | IllegalArgumentException ignored) {
            return null;
        }
    }

    private String prefix(long storefront) {
        if (TenantContextHolder.isIgnore() || TenantContextHolder.getTenantId() == null) {
            throw exception(WECHAT_APP_NOT_READY);
        }
        return "yudao.pay.mall-wechat." + TenantContextHolder.getTenantId() + "." + storefront + ".";
    }

    public boolean available(long storefront, long channel, Object config) {
        if (http == null || !(config instanceof WxPayClientConfig wx) || !"v3".equals(wx.getApiVersion())
                || StrUtil.hasBlank(wx.getMchId(), wx.getAppId(), wx.getPrivateKeyContent(), wx.getApiV3Key(),
                wx.getCertSerialNo(), wx.getPublicKeyId(), wx.getPublicKeyContent())) return false;
        String key = prefix(storefront);
        return wx.getAppId().equals(env.getProperty(key + "app-id"))
                && wx.getMchId().equals(env.getProperty(key + "channels." + channel + ".mch-id"))
                && StrUtil.isNotBlank(env.getProperty(key + "secret"))
                && jdbc.queryForList("SELECT mini_app_id FROM promotion_mall_app WHERE tenant_id=? AND id=?",
                    String.class, TenantContextHolder.getTenantId(), storefront).equals(java.util.List.of(wx.getAppId()));
    }

    public Map<String, String> payer(long storefront, long channel, Object config, String code) {
        if (code == null || !code.matches("[a-zA-Z0-9_-]{1,128}") || !available(storefront, channel, config)) {
            throw exception(WECHAT_APP_NOT_READY);
        }
        String key = prefix(storefront);
        try {
            String id = exchange(((WxPayClientConfig) config).getAppId(), env.getRequiredProperty(key + "secret"), code);
            if (id != null && id.matches("[a-zA-Z0-9_-]{1,128}")) return Map.of("openid", id);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // Never propagate the request URI or response: they contain the app secret and session key.
        }
        throw exception(WECHAT_APP_NOT_READY);
    }

    String exchange(String appId, String secret, String code) throws Exception {
        URI uri = UriComponentsBuilder.fromUri(endpoint)
                .queryParam("appid", "{app}").queryParam("secret", "{secret}").queryParam("js_code", "{code}")
                .queryParam("grant_type", "authorization_code").encode().buildAndExpand(appId, secret, code).toUri();
        var response = http.send(HttpRequest.newBuilder(uri).timeout(timeout).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) return null;
        var body = new ObjectMapper().readTree(response.body());
        if (body == null || (body.has("errcode") && body.path("errcode").asInt(-1) != 0)) return null;
        return body.path("openid").textValue();
    }
}
