package cn.iocoder.yudao.module.system.service.permission;

import cn.iocoder.yudao.framework.common.config.PayDemoAccess;
import cn.iocoder.yudao.module.system.dal.dataobject.permission.MenuDO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PayDemoMenuVisibilityTest {

    @Test
    void accessPolicyHidesDemoTreeAndDescendantsWithoutFilteringRealPayment() {
        MenuServiceImpl service = new MenuServiceImpl();
        var env = new MockEnvironment();
        ReflectionTestUtils.setField(service, "environment", env);
        var base = new MenuDO().setId(1L).setParentId(0L).setStatus(0).setComponent("pay/index");
        var demo = new MenuDO().setId(2L).setParentId(1L).setStatus(0).setComponent("pay/demo/index");
        var order = new MenuDO().setId(3L).setParentId(2L).setStatus(0).setComponent("pay/demo/order/index");
        var button = new MenuDO().setId(4L).setParentId(3L).setStatus(0);
        var real = new MenuDO().setId(5L).setParentId(1L).setStatus(0).setComponent("pay/order/index");
        var menus = List.of(base, demo, order, button, real);
        assertEquals(List.of(base, real), service.filterDisableMenus(menus));
        assertEquals(List.of(base, real), service.filterDisableMenus(List.of(base, order, real)));
        env.setProperty(PayDemoAccess.ENABLED_PROPERTY, "true");
        env.setActiveProfiles("local", "pro");
        assertEquals(List.of(base, real), service.filterDisableMenus(menus));
        env.setActiveProfiles("local");
        assertEquals(menus, service.filterDisableMenus(menus));
    }
}
