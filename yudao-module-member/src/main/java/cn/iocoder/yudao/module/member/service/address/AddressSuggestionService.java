package cn.iocoder.yudao.module.member.service.address;

import cn.iocoder.yudao.framework.ip.core.Area;
import cn.iocoder.yudao.framework.ip.core.enums.AreaTypeEnum;
import cn.iocoder.yudao.framework.ip.core.utils.AreaUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.iocoder.yudao.module.system.framework.paid.PaidApi;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard.Budget;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.Flow;
import java.util.regex.Pattern;

@Service
public class AddressSuggestionService {
    private static final int MAX_BODY = 32_768;
    private static final int LIMIT = 6;
    private static final Pattern POI = Pattern.compile("[\\p{L}\\p{N} .·-]{2,28}");
    private static final Pattern SENSITIVE = Pattern.compile("[0-9]{5,}|[0-9]+\\s*(号|栋|幢|单元|室|楼层)");
    private final AddressSuggestionProperties properties;
    private final PaidApiGuard guard;
    private final ObjectMapper json;
    private final HttpClient http;

    @org.springframework.beans.factory.annotation.Autowired
    public AddressSuggestionService(AddressSuggestionProperties properties, PaidApiGuard guard, ObjectMapper json) {
        this(properties, guard, json, HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeout(properties)))
                .followRedirects(HttpClient.Redirect.NEVER).build());
    }

    AddressSuggestionService(AddressSuggestionProperties properties, PaidApiGuard guard, ObjectMapper json, HttpClient http) {
        this.properties = properties;
        this.guard = guard;
        this.json = json;
        this.http = http;
    }

    private static int timeout(AddressSuggestionProperties p) {
        return Math.max(200, Math.min(3000, p.getTimeoutMs()));
    }

    public boolean enabled(Long tenant) {
        return tenant != null && tenant > 0 && properties.isEnabled()
                && key(tenant) != null && endpoint() != null;
    }

    private String key(Long tenant) {
        if (tenant == null) {
            return null;
        }
        String key = properties.getTenantKeys().get(tenant);
        return key != null && key.matches("[A-Za-z0-9-]{10,128}") ? key : null;
    }

    URI endpoint() {
        try {
            URI uri = URI.create(properties.getEndpoint());
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null
                    || !host.matches("[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+")
                    || !host.chars().anyMatch(Character::isLetter)
                    || properties.getAllowedHosts().stream().noneMatch(host::equalsIgnoreCase)
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !(uri.getPort() == -1 || uri.getPort() == 443)
                    || !uri.getRawPath().matches("/[A-Za-z0-9/_-]+")) {
                return null;
            }
            return uri;
        } catch (IllegalArgumentException | NullPointerException ex) {
            return null;
        }
    }

    public record Suggestion(String name, String address) {}

    public List<Suggestion> suggest(Long tenant, Long member, Integer areaId, String input) {
        String keyword = input == null || input.length() > 80 ? "" : input.strip();
        if (!enabled(tenant) || member == null || member < 1 || areaId == null || areaId < 110101
                || areaId > 659999 || !POI.matcher(keyword).matches()
                || keyword.chars().noneMatch(Character::isLetter) || SENSITIVE.matcher(keyword).find()) {
            return List.of();
        }
        Area area = AreaUtils.getArea(areaId);
        if (area == null || !AreaTypeEnum.DISTRICT.getType().equals(area.getType())
                || !Objects.equals(AreaUtils.getParentIdByType(areaId, AreaTypeEnum.COUNTRY), Area.ID_CHINA)) {
            return List.of();
        }
        try {
            URI url = UriComponentsBuilder.fromUri(endpoint())
                    .queryParam("key", "{key}").queryParam("keyword", "{keyword}")
                    .queryParam("region", areaId).queryParam("region_fix", 1).queryParam("policy", 1)
                    .queryParam("address_format", "short").queryParam("page_index", 1).queryParam("page_size", LIMIT)
                    .encode().buildAndExpand(Map.of("key", key(tenant), "keyword", keyword)).toUri();
            var request = HttpRequest.newBuilder(url).timeout(Duration.ofMillis(timeout(properties)))
                    .header("Accept", "application/json").GET().build();
            String actor = tenant + ":" + member;
            guard.reserve(PaidApi.Resource.ADDRESS_SUGGESTION,
                    new Budget("member:min:" + actor, properties.getMemberPerMinute(), 60_000),
                    new Budget("member:day:" + actor, properties.getMemberPerDay(), 86_400_000),
                    new Budget("tenant:min:" + tenant, properties.getTenantPerMinute(), 60_000),
                    new Budget("tenant:day:" + tenant, properties.getTenantPerDay(), 86_400_000),
                    new Budget("global:day", properties.getGlobalPerDay(), 86_400_000));
            var pending = http.sendAsync(request, ignored -> limitedBody());
            try {
                var response = pending.get(timeout(properties), TimeUnit.MILLISECONDS);
                return response.statusCode() == 200 ? decode(response.body(), areaId) : List.of();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return List.of();
            } finally {
                if (!pending.isDone()) {
                    pending.cancel(true);
                }
            }
        } catch (RuntimeException | ExecutionException | TimeoutException ex) {
            // Never log the URI, key, keyword, or untrusted provider response. Manual entry is always available.
            return List.of();
        }
    }

    List<Suggestion> decode(byte[] body, int areaId) {
        try {
            var root = json.readTree(body);
            if (root == null || root.path("status").asInt(-1) != 0 || !root.path("data").isArray()) {
                return List.of();
            }
            var results = new LinkedHashSet<Suggestion>();
            for (var poi : root.path("data")) {
                if (poi.path("adcode").asInt(-1) != areaId || poi.path("type").asInt(-1) != 0) {
                    continue;
                }
                String title = text(poi.path("title").asText(""), 80);
                String address = text(poi.path("address").asText(""), 160);
                if (!title.isEmpty() && !address.isEmpty()) {
                    results.add(new Suggestion(title, address));
                }
                if (results.size() >= LIMIT) {
                    break;
                }
            }
            return List.copyOf(results);
        } catch (java.io.IOException ex) {
            return List.of();
        }
    }

    private static String text(String raw, int max) {
        String s = raw.strip();
        return s.length() <= max && !s.contains("<") && !s.contains(">")
                && s.chars().noneMatch(Character::isISOControl) ? s : "";
    }

    private static HttpResponse.BodySubscriber<byte[]> limitedBody() {
        var delegate = HttpResponse.BodySubscribers.ofByteArray();
        return new HttpResponse.BodySubscriber<>() {
            private Flow.Subscription subscription;
            private long seen;
            public CompletionStage<byte[]> getBody() {
                return delegate.getBody();
            }
            public void onSubscribe(Flow.Subscription s) {
                subscription = s;
                delegate.onSubscribe(s);
            }
            public void onNext(List<ByteBuffer> chunks) {
                for (var chunk : chunks) {
                    seen += chunk.remaining();
                    if (seen > MAX_BODY) {
                        subscription.cancel();
                        delegate.onError(new IllegalStateException("Response exceeds limit"));
                        return;
                    }
                }
                delegate.onNext(chunks);
            }
            public void onError(Throwable t) {
                delegate.onError(t);
            }
            public void onComplete() {
                delegate.onComplete();
            }
        };
    }
}
