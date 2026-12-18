package cn.iocoder.yudao.module.system.controller.admin.quota;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.infra.dal.mysql.quota.PaidQuotaMapper;
import cn.iocoder.yudao.module.infra.framework.quota.PaidQuotaService;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PaidQuotaControllerTest {
    @Configuration
    @EnableMethodSecurity
    @EnableTransactionManagement
    static class TestSecurity {}
    public static class Permissions {
        boolean write;
        public boolean hasPermission(String permission) {
            return "system:paid-quota:query".equals(permission) ||
                    write && "system:paid-quota:update".equals(permission);
        }
    }

    private final Permissions permissions = new Permissions();
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(
            "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", ""));
    private final ObjectMapper json = new ObjectMapper();
    private PaidQuotaController controller;
    private PaidQuotaService service;

    @BeforeEach
    void init() throws Exception {
        String sql = Files.readString(Path.of("../sql/mysql/upgrade-paid-quota.sql"));
        db.execute(sql.substring(0, sql.indexOf("INSERT INTO system_menu")));
        context.register(TestSecurity.class);
        context.registerBean("ss", Permissions.class, () -> permissions);
        context.registerBean(DataSourceTransactionManager.class, () -> new DataSourceTransactionManager(db.getDataSource()));
        context.registerBean(PaidQuotaService.class, () -> new PaidQuotaService(new PaidQuotaMapper(db), true, List.of(new PaidApiProperties())));
        context.registerBean(PaidQuotaController.class);
        context.refresh();
        controller = context.getBean(PaidQuotaController.class);
        service = context.getBean(PaidQuotaService.class);
        login(1L);
    }

    private void login(long tenant) {
        TenantContextHolder.setTenantId(tenant);
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setUserType(UserTypeEnum.ADMIN.getValue())
                .setId(77L).setTenantId(tenant), new MockHttpServletRequest());
    }

    @AfterEach
    void clear() {
        context.close();
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void permissionTenantVersionAndHardCap() throws Exception {
        var body = json.readTree("{\"key\":\"sms\",\"limit\":7,\"version\":0}");
        assertEquals(500, controller.list().getData().get(0).hardLimit());
        assertThrows(AccessDeniedException.class, () -> controller.update(body));
        permissions.write = true;
        assertTrue(controller.update(body).getData());
        assertThrows(ServiceException.class, () -> controller.update(body));
        assertEquals(7, service.limit("sms"));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM infra_paid_quota_audit WHERE tenant_id=1 AND actor_id=77 AND old_value=500 AND new_value=7", Integer.class));
        var reduced = new PaidApiProperties();
        reduced.setSmsTenantDay(3);
        assertEquals(3, new PaidQuotaService(new PaidQuotaMapper(db), true, List.of(reduced)).limit("sms"));
        TenantContextHolder.setTenantId(2L);
        assertThrows(ServiceException.class, controller::list);
        login(2L);
        assertEquals(500, service.limit("sms"));
        SecurityFrameworkUtils.getLoginUser().setVisitTenantId(7L);
        assertThrows(ServiceException.class, () -> controller.update(body));
        SecurityContextHolder.clearContext();
        assertThrows(ServiceException.class, service::list);
    }

    @Test
    void invalidInputsDoNotWrite() {
        permissions.write = true;
        for (String limit : List.of("-1", "0", "501", "1.2", "null", "\"4\"", "1,\"tenantId\":2")) {
            assertThrows(ServiceException.class, () -> controller.update(json.readTree(
                    "{\"key\":\"sms\",\"version\":0,\"limit\":" + limit + "}")));
        }
        assertThrows(ServiceException.class, () -> service.update("global", 1, 0));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM infra_paid_quota", Integer.class));
    }

    @Test
    void noSilentFallbackOrUnauditedWrite() {
        db.execute("DROP TABLE infra_paid_quota_audit");
        assertThrows(org.springframework.dao.DataAccessException.class, () -> service.update("sms", 2, 0));
        assertEquals(500, service.limit("sms"));
        db.execute("DROP TABLE infra_paid_quota");
        assertThrows(ServiceException.class, () -> service.limit("sms"));
    }
}
