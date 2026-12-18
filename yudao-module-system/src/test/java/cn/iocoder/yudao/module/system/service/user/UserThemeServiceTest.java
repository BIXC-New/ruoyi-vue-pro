package cn.iocoder.yudao.module.system.service.user;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.system.controller.admin.user.vo.profile.UserThemeVO;
import cn.iocoder.yudao.module.system.controller.admin.user.vo.profile.UserThemeVO.Preference;
import jakarta.annotation.Resource;
import jakarta.validation.Validation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;

@Import(UserThemeService.class)
class UserThemeServiceTest extends BaseDbUnitTest {

    @Resource
    private UserThemeService service;
    @Resource
    private javax.sql.DataSource dataSource;

    private void login(long id, long tenant) {
        TenantContextHolder.setTenantId(tenant);
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(id).setUserType(2).setTenantId(tenant),
                new MockHttpServletRequest());
    }

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void ownPreferenceSurvivesNewSessionOnlyForSameTenantAndUser() {
        new JdbcTemplate(dataSource).update("INSERT INTO system_users (id, tenant_id, username, nickname) VALUES "
                + "(11, 7, 'a', 'A'), (12, 7, 'b', 'B'), (13, 8, 'c', 'C')");
        login(11, 7);
        assertEquals(Preference.DEFAULT, service.get().theme());
        UserThemeVO choice = new UserThemeVO(11L, 7L,
                new Preference("header-nav", true, "#ff9800", "#fff", null));
        service.save(choice);
        login(12, 7);
        assertEquals(Preference.DEFAULT, service.get().theme());
        assertThrows(ServiceException.class, () -> service.save(choice));
        login(13, 8);
        assertEquals(Preference.DEFAULT, service.get().theme());
        login(11, 8);
        assertThrows(ServiceException.class, () -> service.save(choice));
        assertThrows(ServiceException.class, () -> service.get());
        login(11, 7);
        assertEquals(choice, service.get());
        TenantContextHolder.setTenantId(8L);
        assertThrows(ServiceException.class, () -> service.get());
        assertThrows(ServiceException.class, () -> service.save(choice));
        login(11, 7);
        service.save(new UserThemeVO(11L, 7L, Preference.DEFAULT));
        assertEquals(Preference.DEFAULT, service.get().theme());
    }

    @Test
    void onlyAcceptsAllowedLayoutsAndHexColors() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(new UserThemeVO(1L, 2L, Preference.DEFAULT)).isEmpty());
            assertEquals(4, validator.validate(new UserThemeVO(1L, 2L,
                    new Preference("unknown", false, "url(x)", "#12", "red"))).size());
        }
    }
}
