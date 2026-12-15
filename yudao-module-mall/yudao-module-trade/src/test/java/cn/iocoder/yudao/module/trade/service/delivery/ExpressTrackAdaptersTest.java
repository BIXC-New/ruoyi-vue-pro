package cn.iocoder.yudao.module.trade.service.delivery;

import cn.iocoder.yudao.module.trade.framework.delivery.config.TradeExpressProperties;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.dto.ExpressTrackQueryReqDTO;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.impl.kd100.Kd100ExpressClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.impl.kdniao.KdNiaoExpressClient;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExpressTrackAdaptersTest {

    @ParameterizedTest
    @ValueSource(strings = {"3", "4", "14"})
    void kuaidi100UsesStructuredStateNotTrackText(String state) {
        var http = mock(RestTemplate.class);
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("""
                        {"state":"%s","data":[{"context":"已签收字样","ftime":"2026-01-01 10:00:00"}]}
                        """.formatted(state)));
        var credentials = new TradeExpressProperties.Kd100Config().setKey("fixture").setCustomer("fixture");
        var snapshot = new Kd100ExpressClient(http, credentials).getTrackSnapshot(query());
        assertEquals(1, snapshot.tracks().size());
        assertEquals("3".equals(state), snapshot.delivered());
    }

    @ParameterizedTest
    @ValueSource(strings = {"3", "2", "4"})
    void kuaidiniaoUsesStructuredStateNotTrackText(String state) {
        var http = mock(RestTemplate.class);
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("""
                        {"Success":true,"State":"%s","Traces":[{"AcceptStation":"已签收字样","AcceptTime":"2026-01-01 10:00:00"}]}
                        """.formatted(state)));
        var credentials = new TradeExpressProperties.KdNiaoConfig().setApiKey("fixture")
                .setBusinessId("fixture").setRequestType("1002");
        var snapshot = new KdNiaoExpressClient(http, credentials).getTrackSnapshot(query());
        assertEquals(1, snapshot.tracks().size());
        assertEquals("3".equals(state), snapshot.delivered());
    }

    private static ExpressTrackQueryReqDTO query() {
        return new ExpressTrackQueryReqDTO().setExpressCode("SF").setLogisticsNo("synthetic");
    }
}
