package cn.iocoder.yudao.framework.security.core.filter;

import cn.iocoder.yudao.framework.security.config.SecurityProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MockLoginPolicyTest {
    @Test
    void requiresExplicitLocalOnlyProfileAndConfiguredSecret() {
        var properties = new SecurityProperties();
        var local = new String[]{"local"};
        assertFalse(TokenAuthenticationFilter.allowsMockLogin(properties, local, true));
        properties.setMockEnable(true);
        assertFalse(TokenAuthenticationFilter.allowsMockLogin(properties, local, true));
        properties.setMockSecret("insecure-short-example");
        assertFalse(TokenAuthenticationFilter.allowsMockLogin(properties, local, true));
        properties.setMockSecret("offline-unit-test-only-0123456789");
        assertFalse(TokenAuthenticationFilter.allowsMockLogin(properties, new String[]{}, true));
        assertFalse(TokenAuthenticationFilter.allowsMockLogin(properties, new String[]{"prod"}, true));
        assertFalse(TokenAuthenticationFilter.allowsMockLogin(properties, new String[]{"local","prod"}, true));
        assertFalse(TokenAuthenticationFilter.allowsMockLogin(properties, local, false));
        assertTrue(TokenAuthenticationFilter.allowsMockLogin(properties, local, true));
    }
}
