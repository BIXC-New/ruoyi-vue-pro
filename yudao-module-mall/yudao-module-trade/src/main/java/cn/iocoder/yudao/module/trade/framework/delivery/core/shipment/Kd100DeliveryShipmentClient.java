package cn.iocoder.yudao.module.trade.framework.delivery.core.shipment;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoConfigDO;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 快递100商家寄件（线上支付）适配器。
 *
 * @see <a href="https://api.kuaidi100.com/document/603cb649a62a19500e19866b.html">商家寄件 API</a>
 */
@Component
public class Kd100DeliveryShipmentClient implements DeliveryShipmentClient {

    public static final String PROVIDER = "KD100";

    private static final String ENDPOINT = "https://poll.kuaidi100.com/order/borderapi.do";
    private static final String APPOINTMENT_ENDPOINT = "https://poll.kuaidi100.com/border/appointmentTimeSlots";
    private static final String SF_CARRIER_CODE = "shunfeng";
    private static final List<String> APPOINTMENT_DAYS = List.of("今天", "明天", "后天");
    private static final Set<String> REJECTION_CODES = Set.of("400", "503", "600", "601", "700");

    private final RestTemplate restTemplate;

    public Kd100DeliveryShipmentClient(RestTemplateBuilder builder) {
        this.restTemplate = builder.connectTimeout(Duration.ofSeconds(3))
                .readTimeout(Duration.ofSeconds(8)).build();
    }

    @Override
    public String getProviderName() {
        return "快递100";
    }

    @Override
    public String getProvider() {
        return PROVIDER;
    }

    @Override
    public List<Quote> quote(DeliveryAutoConfigDO config, Parcel parcel, List<String> carrierCodes) {
        JsonNode data = request(config, "batchPrice", Map.of("kuaidiComList", carrierCodes,
                "sendManPrintAddr", config.getSenderAddress(), "recManPrintAddr", parcel.receiverAddress(),
                "weight", parcel.weight().toPlainString())).path("data");
        List<Quote> quotes = new ArrayList<>();
        if (data.isArray()) {
            for (JsonNode item : data) {
                String carrierCode = StrUtil.nullToEmpty(read(item, "kuaidiCom")).toLowerCase(Locale.ROOT);
                String price = read(item, "price");
                if (carrierCodes.contains(carrierCode) && price != null && price.matches("\\d{1,8}(\\.\\d{1,2})?")) {
                    quotes.add(new Quote(carrierCode, new BigDecimal(price),
                            read(item, "serviceType"), null));
                }
            }
        }
        return checkRequiredAppointments(config, parcel, quotes);
    }

    private List<Quote> checkRequiredAppointments(DeliveryAutoConfigDO config, Parcel parcel, List<Quote> quotes) {
        List<Quote> sorted = quotes.stream()
                .sorted(Comparator.comparing(Quote::price).thenComparing(Quote::carrierCode)).toList();
        for (Quote quote : sorted) {
            if (!SF_CARRIER_CODE.equals(quote.carrierCode())) {
                return List.of(quote);
            }
            PickupWindow window = findPickupWindow(config, parcel, quote);
            if (window != null) {
                return List.of(new Quote(quote.carrierCode(), quote.price(), quote.serviceType(), window));
            }
        }
        return List.of();
    }

    private PickupWindow findPickupWindow(DeliveryAutoConfigDO config, Parcel parcel, Quote quote) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("kuaidiCom", quote.carrierCode());
        params.put("sendManPrintAddr", config.getSenderAddress());
        params.put("recManPrintAddr", parcel.receiverAddress());
        if (StrUtil.isNotBlank(quote.serviceType())) {
            params.put("serviceType", quote.serviceType());
        }
        JsonNode data = request(config, APPOINTMENT_ENDPOINT, null, params).path("data");
        if (!data.path("supportAppointment").asBoolean()) {
            return null;
        }
        for (String day : APPOINTMENT_DAYS) {
            for (JsonNode date : data.path("appointmentTimeSlotList")) {
                if (!day.equals(read(date, "dayType"))) {
                    continue;
                }
                for (JsonNode value : date.path("appointmentSlots")) {
                    String time = value.asText();
                    if (time.matches("[0-2][0-9]:[0-5][0-9]-[0-2][0-9]:[0-5][0-9]")) {
                        return new PickupWindow(day, time.substring(0, 5), time.substring(6));
                    }
                }
            }
        }
        return null;
    }

    @Override
    public Result place(DeliveryAutoConfigDO config, Parcel parcel, Quote quote,
                        String reference, String callbackUrl, String callbackSalt) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("kuaidicom", quote.carrierCode());
        params.put("recManName", parcel.receiverName());
        params.put("recManMobile", parcel.receiverMobile());
        params.put("recManPrintAddr", parcel.receiverAddress());
        params.put("sendManName", config.getSenderName());
        params.put("sendManMobile", config.getSenderMobile());
        params.put("sendManPrintAddr", config.getSenderAddress());
        params.put("cargo", parcel.cargo());
        params.put("weight", parcel.weight().toPlainString());
        params.put("payment", "SHIPPER");
        if (StrUtil.isNotBlank(quote.serviceType())) {
            params.put("serviceType", quote.serviceType());
        }
        if (quote.pickupWindow() != null) {
            params.put("dayType", quote.pickupWindow().dayType());
            params.put("pickupStartTime", quote.pickupWindow().start());
            params.put("pickupEndTime", quote.pickupWindow().end());
        }
        params.put("thirdOrderId", reference);
        params.put("callBackUrl", callbackUrl);
        params.put("salt", callbackSalt);
        JsonNode response = request(config, "bOrder", params);
        JsonNode data = response.path("data");
        String taskId = identifier(data, "taskId", 64);
        if (taskId == null) {
            throw new DeliveryShipmentException("NO_TASK_ID", "平台已响应，但未返回可核对的任务编号", false);
        }
        return new Result("200", "快递平台已受理寄件", taskId, identifier(data, "orderId", 64),
                identifier(data, "kuaidinum", 32), quote.carrierCode(), null);
    }

    @Override
    public Result detail(DeliveryAutoConfigDO config, String taskId) {
        JsonNode data = request(config, "detail", Map.of("taskId", taskId)).path("data");
        if (!taskId.equals(identifier(data, "taskId", 64))) {
            throw new DeliveryShipmentException("TASK_MISMATCH", "快递平台详情的任务编号不匹配", false);
        }
        return new Result("200", "快递平台详情查询成功", taskId, identifier(data, "orderId", 64),
                identifier(data, "kuaidiNum", 32), identifier(data, "kuaidiCom", 32),
                identifier(data, "status", 16));
    }

    public static boolean verifyCallback(String param, String signature, String salt) {
        String expected = DigestUtil.md5Hex(param + salt).toUpperCase(Locale.ROOT);
        return java.security.MessageDigest.isEqual(expected.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                signature.toUpperCase(Locale.ROOT).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    private JsonNode request(DeliveryAutoConfigDO config, String method, Map<String, ?> params) {
        return request(config, ENDPOINT, method, params);
    }

    private JsonNode request(DeliveryAutoConfigDO config, String url, String method, Map<String, ?> params) {
        String param = JsonUtils.toJsonString(params);
        String time = Long.toString(System.currentTimeMillis());
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        if (method != null) {
            form.add("method", method);
        }
        form.add("key", config.getApiKey());
        form.add("t", time);
        form.add("param", param);
        form.add("sign", DigestUtil.md5Hex(param + time + config.getApiKey() + config.getApiSecret())
                .toUpperCase(Locale.ROOT));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        JsonNode response;
        try {
            response = restTemplate.postForObject(url, new HttpEntity<>(form, headers), JsonNode.class);
        } catch (RuntimeException ex) {
            // HTTP 异常可能携带平台报文，业务日志只保留受控提示。
            throw new DeliveryShipmentException("TRANSPORT", "快递平台请求失败或返回无法解析", false);
        }
        if (response == null || !response.path("result").isBoolean()) {
            throw new DeliveryShipmentException("INVALID_RESPONSE", "快递平台响应缺少处理结果", false);
        }
        String code = identifier(response, "returnCode", 16);
        if (!response.path("result").asBoolean() || !"200".equals(code)) {
            code = code == null ? "INVALID_CODE" : code;
            throw new DeliveryShipmentException(code, responseMessage(code), REJECTION_CODES.contains(code));
        }
        return response;
    }

    private String responseMessage(String code) {
        return switch (code) {
            case "400" -> "快递平台拒绝请求，请检查地址、快递产品和寄件参数";
            case "500" -> "快递平台服务异常";
            case "501" -> "快递平台提示重复提交，请核对原任务";
            case "503" -> "快递平台签名验证失败，请检查 Secret";
            case "600", "601" -> "快递平台授权或账户余额异常";
            case "700" -> "快递平台拒绝回调地址";
            default -> "快递平台返回业务异常";
        };
    }

    private String identifier(JsonNode node, String field, int maxLength) {
        String value = read(node, field);
        return value != null && value.length() <= maxLength && value.matches("[A-Za-z0-9_-]+") ? value : null;
    }

    private String read(JsonNode node, String field) {
        return StrUtil.blankToDefault(node.path(field).asText(null), null);
    }

}
