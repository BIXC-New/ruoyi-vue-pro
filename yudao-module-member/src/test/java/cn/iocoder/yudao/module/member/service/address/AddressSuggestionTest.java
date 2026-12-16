package cn.iocoder.yudao.module.member.service.address;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AddressSuggestionTest {
    private final AddressSuggestionProperties properties = new AddressSuggestionProperties();
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final HttpClient client = mock(HttpClient.class);
    private final AddressSuggestionService service = new AddressSuggestionService(properties, redis, new ObjectMapper(), client);

    AddressSuggestionTest() {
        properties.setEndpoint("https://maps.example.test/poi/input");
        properties.setAllowedHosts(List.of("maps.example.test"));
        properties.setTenantKeys(Map.of(1L, "FAKE-TEST-KEY-XXXXX"));
    }

    @Test
    void failClosedForDisabledWrongTenantOrEndpointAndPrivateOrInvalidInput() {
        assertFalse(service.enabled(1L));
        properties.setEnabled(true);
        assertTrue(service.enabled(1L));
        assertFalse(service.enabled(2L));
        for (String url : List.of("http://maps.example.test/poi", "https://maps.example.test.evil.test/poi",
                "https://maps.example.test@evil.test/poi", "https://maps.example.test:8443/poi",
                "https://maps.example.test/poi?secret=x", "https://maps.example.test/poi#fragment")) {
            properties.setEndpoint(url);
            assertFalse(service.enabled(1L), url);
        }
        properties.setEndpoint("https://maps.example.test/poi/input");
        assertEquals(List.of(), service.suggest(1L, 2L, 370100, "广场"));
        assertEquals(List.of(), service.suggest(2L, 2L, 370102, "广场"));
        assertEquals(List.of(), service.suggest(1L, 2L, 370102, "广场13812345678"));
        assertEquals(List.of(), service.suggest(1L, 2L, 370102, "广场18号楼"));
        verifyNoInteractions(client, redis);
    }

    @Test
    @SuppressWarnings("unchecked")
    void constrainsRequestAndFiltersResultByDistrictThenOmitsCoordinates() {
        properties.setEnabled(true);
        when(redis.execute(any(RedisScript.class), anyList())).thenReturn(1L);
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("""
                {"status":0,"data":[
                   {"type":0,"adcode":370102,"title":"某广场","address":"中心路","location":{"lat":1,"lng":2}},
                   {"type":0,"adcode":370102,"title":"某广场","address":"中心路"},
                   {"type":0,"adcode":370103,"title":"其他区广场","address":"别处"},
                   {"type":4,"adcode":370102,"title":"行政区","address":"区"},
                   {"type":0,"adcode":370102,"title":"<script>","address":"不显示"}
                ]}
                """.getBytes(StandardCharsets.UTF_8));
        when(client.sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(CompletableFuture.completedFuture(response));
        assertEquals(List.of(new AddressSuggestionService.Suggestion("某广场", "中心路")),
                service.suggest(1L, 2L, 370102, "广场"));
        var sent = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).sendAsync(sent.capture(), any());
        assertEquals("maps.example.test", sent.getValue().uri().getHost());
        assertEquals(Set.of("key", "keyword", "region", "region_fix", "policy", "address_format", "page_index", "page_size"),
                Arrays.stream(sent.getValue().uri().getRawQuery().split("&"))
                        .map(pair -> pair.substring(0, pair.indexOf('='))).collect(java.util.stream.Collectors.toSet()));
        assertTrue(sent.getValue().uri().getRawQuery().contains("region=370102&region_fix=1"));
        verify(redis).execute(any(RedisScript.class), eq(List.of("member:address:suggestions:v1:member:1:2")));
        verify(redis).execute(any(RedisScript.class), eq(List.of("member:address:suggestions:v1:tenant:1")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void quotaAndRedisFailureBothPreventProviderCall() {
        properties.setEnabled(true);
        when(redis.execute(any(RedisScript.class), anyList())).thenReturn(1L, 181L)
                .thenThrow(new IllegalStateException("redis unavailable"));
        assertEquals(List.of(), service.suggest(1L, 2L, 370102, "广场"));
        assertEquals(List.of(), service.suggest(1L, 2L, 370102, "广场"));
        verifyNoInteractions(client);
    }
}
