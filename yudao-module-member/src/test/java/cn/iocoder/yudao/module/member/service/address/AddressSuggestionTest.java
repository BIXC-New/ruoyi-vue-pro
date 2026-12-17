package cn.iocoder.yudao.module.member.service.address;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.controller.app.address.AppAddressController;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import cn.iocoder.yudao.module.system.framework.paid.PaidApi;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard.Budget;

import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AddressSuggestionTest {
    private final AddressSuggestionProperties properties = new AddressSuggestionProperties();
    private final PaidApiGuard guard = mock(PaidApiGuard.class);
    private final HttpClient client = mock(HttpClient.class);
    private final AddressSuggestionService service = new AddressSuggestionService(properties, guard, new ObjectMapper(), client);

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
        verifyNoInteractions(client, guard);
    }

    @Test
    @SuppressWarnings("unchecked")
    void constrainsRequestAndFiltersResultByDistrictThenOmitsCoordinates() {
        properties.setEnabled(true);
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
        verify(guard).reserve(PaidApi.Resource.ADDRESS_SUGGESTION,
                new Budget("member:min:1:2", 12, 60_000), new Budget("member:day:1:2", 120, 86_400_000),
                new Budget("tenant:min:1", 180, 60_000), new Budget("tenant:day:1", 2000, 86_400_000),
                new Budget("global:day", 10000, 86_400_000));
    }

    @Test
    void quotaAndRedisFailureBothPreventProviderCall() {
        properties.setEnabled(true);
        doThrow(new IllegalStateException("quota")).doThrow(new IllegalStateException("redis unavailable"))
                .when(guard).reserve(eq(PaidApi.Resource.ADDRESS_SUGGESTION), any(Budget[].class));
        assertEquals(List.of(), service.suggest(1L, 2L, 370102, "广场"));
        assertEquals(List.of(), service.suggest(1L, 2L, 370102, "广场"));
        verifyNoInteractions(client);
    }

    @Test
    void mismatchedTenantCannotSpendConfiguredKey() {
        properties.setEnabled(true);
        var controller = new AppAddressController();
        ReflectionTestUtils.setField(controller, "suggestions", service);
        try {
            TenantContextHolder.setTenantId(1L);
            SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(2L).setUserType(UserTypeEnum.MEMBER.getValue())
                    .setTenantId(2L), new MockHttpServletRequest());
            assertFalse(controller.suggestionsEnabled(new MockHttpServletResponse()).getData());
            assertTrue(controller.suggest(new AppAddressController.SuggestionQuery(370102, "广场"),
                    new MockHttpServletResponse()).getData().isEmpty());
            verifyNoInteractions(client, guard);
        } finally {
            SecurityContextHolder.clearContext();
            TenantContextHolder.clear();
        }
    }
}
