package cn.iocoder.yudao.module.member.service.age;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.controller.app.auth.vo.AppAuthRegisterReqVO;
import cn.iocoder.yudao.module.member.controller.app.user.vo.AppAgeProfileReqVO;
import cn.iocoder.yudao.module.member.controller.app.user.vo.AppMemberUserUpdateReqVO;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberAgeMapper;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberUserMapper;
import cn.iocoder.yudao.module.member.service.user.MemberUserServiceImpl;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import net.sf.jsqlparser.expression.LongValue;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.time.*;
import java.util.UUID;

import static cn.iocoder.yudao.module.member.service.age.MemberAgePolicy.Status.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class MemberAgeTest {
    private final MemberAgePolicy policy = at("2027-02-28T15:59:59Z");

    private static MemberAgePolicy at(String instant) {
        return new MemberAgePolicy(19, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    @Test
    void defaultIsEighteenAndTheEighteenthBirthdayIsInclusive() throws Exception {
        var value = MemberAgePolicy.class.getConstructor(int.class).getParameters()[0]
                .getAnnotation(org.springframework.beans.factory.annotation.Value.class);
        assertEquals("${yudao.member.minimum-age:18}", value.value());
        var midnight = new MemberAgePolicy(18, Clock.fixed(Instant.parse("2026-12-13T16:00:00Z"), ZoneOffset.UTC));
        assertEquals(VERIFIED, midnight.evaluate(LocalDate.of(2008, 12, 14)).status());
        assertEquals(UNDERAGE, midnight.evaluate(LocalDate.of(2008, 12, 15)).status());
    }

    @Test
    void shanghaiCalendarCutoffAndLeapBirthday() {
        assertEquals(VERIFIED, policy.evaluate(LocalDate.of(2008, 2, 28)).status());
        assertEquals(UNDERAGE, policy.evaluate(LocalDate.of(2008, 2, 29)).status());
        var midnight = at("2027-02-28T16:00:00Z");
        assertEquals(VERIFIED, midnight.evaluate(LocalDate.of(2008, 2, 29)).status());
        assertEquals(VERIFIED, midnight.evaluate(LocalDate.of(2008, 3, 1)).status());
        assertEquals(UNDERAGE, midnight.evaluate(LocalDate.of(2008, 3, 2)).status());
        assertThrows(IllegalArgumentException.class, () -> new MemberAgePolicy(17));
        assertEquals(1004001008, assertThrows(ServiceException.class,
                () -> policy.validate(LocalDate.of(2030, 1, 1), 1)).getCode());
        assertThrows(ServiceException.class, () -> policy.validate(LocalDate.of(2000, 1, 1), 3));
    }

    @Test
    void strictRegistrationAndNoGenericBirthdayWrite() throws Exception {
        ObjectMapper json = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        for (String date : new String[]{"\"2001-02-29\"", "\"2000-2-3\"", "946684800000", "[2000,1,1]"}) {
            assertThrows(IOException.class, () -> json.readValue("{\"birthday\":" + date + "}", AppAuthRegisterReqVO.class));
        }
        assertThrows(IOException.class, () -> json.readValue("{\"sex\":1.6}", AppAgeProfileReqVO.class));
        var dto = json.readValue("{\"birthday\":\"2000-02-29\",\"sex\":0}", AppAuthRegisterReqVO.class);
        assertEquals(LocalDate.of(2000, 2, 29), dto.getBirthday());
        assertEquals(0, dto.getSex());
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var empty = new AppAuthRegisterReqVO();
            assertTrue(validator.validateProperty(empty, "birthday").isEmpty());
            assertTrue(validator.validateProperty(empty, "sex").isEmpty());
            empty.setSex(-1);
            assertFalse(validator.validateProperty(empty, "sex").isEmpty());
        }
        var update = json.readValue("{\"birthday\":\"2000-02-29\",\"sex\":0}", AppMemberUserUpdateReqVO.class);
        assertFalse(json.valueToTree(update).has("birthday"));
    }

    @Test
    void registrationCanOmitAgeOrProvideAValidMinorBirthday() {
        policy.validateOptionalProfile(null, null);
        policy.validateOptionalProfile(LocalDate.of(2018, 1, 2), null);
        assertEquals(UNDERAGE, policy.validate(LocalDate.of(2018, 1, 2), 0).status());
        assertThrows(ServiceException.class, () -> policy.validateOptionalProfile(LocalDate.of(2099, 1, 2), 0));
    }

    @Test
    void automaticPhoneAndSocialAccountsAndRegistrationWithoutProfile() {
        var users = new MemberUserServiceImpl();
        ReflectionTestUtils.setField(users, "memberUserMapper", mock(MemberUserMapper.class));
        ReflectionTestUtils.setField(users, "passwordEncoder", mock(PasswordEncoder.class));
        TransactionSynchronizationManager.initSynchronization();
        try {
            var phone = users.createUserIfAbsent("synthetic", "local", 1);
            var social = users.createUser("synthetic", null, "local", 1);
            assertNull(phone.getBirthday());
            assertNull(social.getBirthday());
            assertEquals(REQUIRED, policy.evaluate(null).status());
            assertNull(users.createUserForRegister("test", "demo", "dummy", "local", 1, null, null).getBirthday());
            var birthday = LocalDate.of(2000, 1, 1);
            var registered = users.createUserForRegister("test", "demo", "dummy", "local", 1, birthday, 0);
            assertEquals(birthday.atStartOfDay(), registered.getBirthday());
            assertEquals(0, registered.getSex());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    private static void login(long id, long tenant, int type) {
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(id).setTenantId(tenant).setUserType(type), new MockHttpServletRequest());
    }

    @Test
    void realSqlScopedToActiveMemberAndFirstWriteOnly() throws Exception {
        TenantContextHolder.setTenantId(1L);
        var ds = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), ds));
        var plugin = new MybatisPlusInterceptor();
        plugin.addInnerInterceptor(new TenantLineInnerInterceptor(
                () -> new LongValue(TenantContextHolder.getRequiredTenantId())));
        config.addInterceptor(plugin);
        config.setLocalCacheScope(LocalCacheScope.STATEMENT);
        config.addMapper(MemberAgeMapper.class);
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession();
             var sql = session.getConnection().createStatement()) {
            sql.execute("""
                CREATE TABLE member_user(id BIGINT,tenant_id BIGINT,status INT,deleted INT,birthday TIMESTAMP,sex INT,update_time TIMESTAMP);
                INSERT INTO member_user VALUES (1,1,0,0,NULL,0,NULL),(1,2,0,0,'1980-01-01',2,NULL),
                 (5,1,0,0,NULL,0,NULL),(2,1,0,0,'2015-01-01',0,NULL),(3,1,1,0,'1980-01-01',0,NULL),(4,1,0,1,'1980-01-01',0,NULL);
                """);
            var service = new MemberAgeService(session.getMapper(MemberAgeMapper.class), policy);
            assertEquals(401, assertThrows(ServiceException.class, service::requireVerified).getCode());
            login(1, 2, 1);
            assertEquals(403, assertThrows(ServiceException.class, service::requireVerified).getCode());
            login(1, 1, 2);
            assertEquals(403, assertThrows(ServiceException.class, service::requireVerified).getCode());
            for (long id : new long[]{3, 4}) {
                login(id, 1, 1);
                assertEquals(401, assertThrows(ServiceException.class, service::requireVerified).getCode());
            }
            var input = new AppAgeProfileReqVO().setBirthday(LocalDate.of(1998, 5, 1)).setSex(1);
            login(5, 1, 1);
            var minor = new AppAgeProfileReqVO().setBirthday(LocalDate.of(2016, 9, 23)).setSex(0);
            assertEquals(UNDERAGE, service.complete(minor).status());
            assertEquals(UNDERAGE, service.status().status());
            assertEquals(1004001006, assertThrows(ServiceException.class, service::requireVerified).getCode());
            assertEquals(1004001007, assertThrows(ServiceException.class, () -> service.complete(input)).getCode());
            login(2, 1, 1);
            assertEquals(1004001006, assertThrows(ServiceException.class, service::requireVerified).getCode());
            assertEquals(1004001007, assertThrows(ServiceException.class, () -> service.complete(input)).getCode());
            login(1, 1, 1);
            assertEquals(1004001005, assertThrows(ServiceException.class, service::requireVerified).getCode());
            assertEquals(VERIFIED, service.complete(input).status());
            service.requireVerified();
            assertEquals(1004001007, assertThrows(ServiceException.class, () -> service.complete(input)).getCode());
            try (var rows = sql.executeQuery("SELECT birthday,sex FROM member_user WHERE id=1 ORDER BY tenant_id")) {
                assertTrue(rows.next());
                assertEquals(input.getBirthday(), rows.getDate(1).toLocalDate());
                assertEquals(1, rows.getInt(2));
                assertTrue(rows.next());
                assertEquals(LocalDate.of(1980, 1, 1), rows.getDate(1).toLocalDate());
                assertEquals(2, rows.getInt(2));
            }
        }
    }
}
