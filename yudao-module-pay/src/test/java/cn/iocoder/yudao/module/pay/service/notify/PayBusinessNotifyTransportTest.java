package cn.iocoder.yudao.module.pay.service.notify;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

/** Synthetic, loopback-only receiving service; no payment or third-party calls. */
class PayBusinessNotifyTransportTest {
    @Test
    void receivesJsonAndTenantHeaderAndDoesNotForwardOnAChangedDestination() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var requests = new AtomicInteger();
        var url = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/accepted", ex -> {
            assertEquals("9",ex.getRequestHeaders().getFirst("tenant-id"));
            var body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals("{\"test\":true}",body);
            requests.incrementAndGet();
            byte[] response = "{\"code\":0,\"msg\":\"test\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200,response.length);
            ex.getResponseBody().write(response);
            ex.close();
        });
        server.createContext("/moved", ex -> {
            ex.getResponseHeaders().set("Location",url + "/accepted");
            ex.sendResponseHeaders(307,-1);
            ex.close();
        });
        server.createContext("/large", ex -> {
            byte[] body = new byte[32768];
            ex.sendResponseHeaders(200,body.length);
            try {
                ex.getResponseBody().write(body);
            } finally {
                ex.close();
            }
        });
        server.start();
        try {
            assertTrue(PayBusinessNotifyTransport.post(url+"/accepted",Map.of("tenant-id","9"),"{\"test\":true}").isSuccess());
            assertThrows(IllegalStateException.class, () -> PayBusinessNotifyTransport.post(url+"/moved",Map.of("tenant-id","9"),"{}"));
            assertThrows(IllegalStateException.class, () -> PayBusinessNotifyTransport.post(url+"/large",Map.of("tenant-id","9"),"{}"));
            assertEquals(1,requests.get());
        } finally {
            server.stop(0);
        }
    }
}
