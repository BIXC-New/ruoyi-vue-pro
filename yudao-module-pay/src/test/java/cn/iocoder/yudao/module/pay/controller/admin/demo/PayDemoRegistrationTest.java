package cn.iocoder.yudao.module.pay.controller.admin.demo;

import cn.iocoder.yudao.framework.common.config.PayDemoAccess;
import cn.iocoder.yudao.module.pay.service.demo.PayDemoOrderService;
import cn.iocoder.yudao.module.pay.service.demo.PayDemoWithdrawService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class PayDemoRegistrationTest {

    @Test
    void controllersRequireLocalOnlyAndExplicitOptIn() {
        verify(false, null, "local");
        verify(false, "false", "local");
        verify(false, "yes", "local");
        verify(false, "true");
        verify(false, "true", "dev");
        verify(false, "true", "prod");
        verify(false, "true", "pro");
        verify(false, "true", "local", "dev");
        verify(false, "true", "local", "prod");
        verify(false, "true", "local", "pro");
        verify(true, "true", "local");
    }

    private void verify(boolean enabled, String flag, String... profiles) {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles(profiles);
            if (flag != null) {
                context.getEnvironment().getPropertySources().addFirst(
                        new MapPropertySource("fixture", Map.of(PayDemoAccess.ENABLED_PROPERTY, flag)));
            }
            var orders = mock(PayDemoOrderService.class);
            var withdrawals = mock(PayDemoWithdrawService.class);
            context.registerBean(PayDemoOrderService.class, () -> orders);
            context.registerBean(PayDemoWithdrawService.class, () -> withdrawals);
            context.register(PayDemoOrderController.class, PayDemoWithdrawController.class);
            context.refresh();
            assertEquals(enabled, !context.getBeansOfType(PayDemoOrderController.class).isEmpty());
            assertEquals(enabled, !context.getBeansOfType(PayDemoWithdrawController.class).isEmpty());
            verifyNoInteractions(orders, withdrawals);
        }
    }
}
