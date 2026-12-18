package cn.iocoder.yudao.module.pay.convert.channel;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.PayClientConfig;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.alipay.AlipayPayClientConfig;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.pay.enums.ErrorCodeConstants.CHANNEL_CONFIG_INVALID;

/** Public metadata is explicitly selected. Adding a new provider property can never expose it by default. */
public final class PayChannelCredentials {
    private static final List<String> WX_PUBLIC = List.of("appId", "mchId", "apiVersion", "certSerialNo", "publicKeyId");
    private static final List<String> WX_MATERIAL = List.of("mchKey","keyContent","privateKeyContent","apiV3Key","publicKeyContent");
    private static final List<String> ALI_PUBLIC = List.of("serverUrl", "appId", "signType", "mode", "encryptType");
    private static final List<String> ALI_MATERIAL = List.of("privateKey","alipayPublicKey","appCertContent","alipayPublicCertContent","rootCertContent","encryptKey");

    private PayChannelCredentials() {}

    public static String describe(PayClientConfig config) {
        ObjectNode dto = JsonUtils.getObjectMapper().createObjectNode();
        if (config == null) {
            return dto.toString();
        }
        ObjectNode source = JsonUtils.getObjectMapper().valueToTree(config);
        List<String> metadata = config instanceof WxPayClientConfig ? WX_PUBLIC
                : config instanceof AlipayPayClientConfig ? ALI_PUBLIC : List.of();
        for (String field : metadata) if (source.hasNonNull(field)) {
            dto.set(field, source.get(field));
        }
        ObjectNode flags = dto.putObject("configured");
        for (String field : material(config)) flags.put(field, !source.path(field).asText("").isBlank());
        return dto.toString();
    }

    private static List<String> material(PayClientConfig config) {
        return config instanceof WxPayClientConfig ? WX_MATERIAL
                : config instanceof AlipayPayClientConfig ? ALI_MATERIAL : List.of();
    }

    public record Edit(String json, boolean replaced) {}

    public static Edit merge(PayClientConfig stored, String change) {
        try {
            JsonNode parsed = JsonUtils.getObjectMapper().readTree(change);
            if (!(parsed instanceof ObjectNode next)) {
                throw exception(CHANNEL_CONFIG_INVALID);
            }
            next.remove(List.of("configured", "@class"));
            if (stored == null) {
                return new Edit(next.toString(), false);
            }
            ObjectNode old = JsonUtils.getObjectMapper().valueToTree(stored);
            boolean replaced = false;
            for (String field : material(stored)) {
                JsonNode value = next.get(field);
                if (value == null || value.isNull() || (value.isTextual() && value.asText().isBlank())) {
                    if (old.hasNonNull(field)) {
                        next.set(field, old.get(field));
                    }
                    else {
                        next.remove(field);
                    }
                } else {
                    if (!value.isTextual()) {
                        throw exception(CHANNEL_CONFIG_INVALID);
                    }
                    if (!value.equals(old.get(field))) {
                        replaced = true;
                    }
                }
            }
            // Merchant identity or gateway changes deserve the same permission as rotating a credential.
            for (String field : stored instanceof WxPayClientConfig ? WX_PUBLIC : stored instanceof AlipayPayClientConfig ? ALI_PUBLIC : List.<String>of())
                if (!next.path(field).asText("").equals(old.path(field).asText(""))) {
                    replaced = true;
                }
            return new Edit(next.toString(), replaced);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // Never log raw configuration or parser exception text.
            throw exception(CHANNEL_CONFIG_INVALID);
        }
    }
}
