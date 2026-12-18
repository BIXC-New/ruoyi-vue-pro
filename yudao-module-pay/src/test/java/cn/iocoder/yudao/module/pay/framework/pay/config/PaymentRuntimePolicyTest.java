package cn.iocoder.yudao.module.pay.framework.pay.config;

import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.NonePayClientConfig;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.PayClientFactoryImpl;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static cn.iocoder.yudao.module.pay.enums.notify.PayNotifyTypeEnum.*;
import static org.junit.jupiter.api.Assertions.*;

class PaymentRuntimePolicyTest {
    private static PayRuntimePolicy policy(boolean flag, String list, String... profiles) {
        var env = new MockEnvironment();
        env.setActiveProfiles(profiles);
        return new PayRuntimePolicy(env, flag, list);
    }

    @Test
    void optInInDevAndLocalOnly() {
        for (String name : new String[]{"dev", "local"}) {
            var p = policy(true, "", name);
            assertTrue(p.mockAllowed());
            assertNotNull(new PayClientFactoryImpl(p.mockAllowed()).createOrUpdatePayClient(1L, "mock", new NonePayClientConfig()));
        }
        assertFalse(policy(false,"","dev").mockAllowed());
        for (String[] names : new String[][]{{}, {"prod"}, {"pro"}, {"staging"}, {"development"}, {"dev", "prod"}, {"local", "unknown"}}) {
            var p = policy(true, "", names);
            assertFalse(p.mockAllowed());
            assertThrows(RuntimeException.class, () -> new PayClientFactoryImpl(p.mockAllowed()).createOrUpdatePayClient(1L, "mock", new NonePayClientConfig()));
        }
    }

    @Test
    void callbackIsBoundToTenantAppAndEvent() {
        String url = "https://merchant.example.invalid/business/paid";
        var p = policy(false, "3/store/order=" + url, "prod");
        assertDoesNotThrow(() -> p.requireDestination(3L, "store", ORDER, url));
        assertThrows(RuntimeException.class, () -> p.requireDestination(4L, "store", ORDER, url));
        assertThrows(RuntimeException.class, () -> p.requireDestination(3L, "second-shop", ORDER, url));
        assertThrows(RuntimeException.class, () -> p.requireDestination(3L, "store", REFUND, url));
        assertThrows(RuntimeException.class, () -> p.requireDestination(3L, "store", ORDER, url + "/other"));
    }

    @Test
    void builtInDeveloperCallbackIsEventSpecificAndNeverProduction() {
        String url = "http://127.0.0.1:48080/app-api/trade/order/update-paid";
        assertDoesNotThrow(() -> policy(false, "", "dev").requireDestination(1L, "mall", ORDER, url));
        assertThrows(RuntimeException.class, () -> policy(false, "", "dev").requireDestination(1L, "mall", REFUND, url));
        assertThrows(RuntimeException.class, () -> policy(true, "", "prod").requireDestination(1L, "mall", ORDER, url));
    }
}
