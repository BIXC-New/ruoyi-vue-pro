package cn.iocoder.yudao.module.member.service.address;

import cn.iocoder.yudao.framework.tenant.config.TenantProperties;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.db.TenantDatabaseInterceptor;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.LocalCacheScope;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.UUID;

import cn.iocoder.yudao.module.member.dal.mysql.address.MemberAddressMapper;
import cn.iocoder.yudao.module.member.controller.app.address.vo.AppAddressUpdateReqVO;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class AddressTenantAuthorizationTest {
    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    void queriesAndActionsRespectTenantAndOwner() throws Exception {
        TenantContextHolder.setTenantId(11L);
        var source = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE", "sa", "");
        var config = new MybatisConfiguration(new Environment("fixture", new JdbcTransactionFactory(), source));
        config.setLocalCacheScope(LocalCacheScope.STATEMENT);
        var plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantDatabaseInterceptor(new TenantProperties())));
        config.addInterceptor(plugins);

        config.addMapper(MemberAddressMapper.class);
        try (var session = new MybatisSqlSessionFactoryBuilder().build(config).openSession();
             var statement = session.getConnection().createStatement()) {
            statement.execute("""
                CREATE TABLE member_address(id BIGINT PRIMARY KEY,user_id BIGINT,tenant_id BIGINT,name VARCHAR(32),
                  mobile VARCHAR(32),area_id BIGINT,detail_address VARCHAR(64),default_status BOOLEAN,
                  creator VARCHAR(32),updater VARCHAR(32),create_time TIMESTAMP,update_time TIMESTAMP,deleted BOOLEAN);
                INSERT INTO member_address(id,user_id,tenant_id,name,default_status,deleted) VALUES
                  (1,42,11,'fixture-a',TRUE,FALSE),(2,43,11,'fixture-b',TRUE,FALSE),
                  (3,42,12,'fixture-c',TRUE,FALSE),(4,42,11,'fixture-deleted',TRUE,TRUE),
                  (5,43,12,'fixture-d',TRUE,FALSE);
                """);
            var service = new AddressServiceImpl();
            ReflectionTestUtils.setField(service, "memberAddressMapper", session.getMapper(MemberAddressMapper.class));
            assertEquals(1L, service.getDefaultUserAddress(42L).getId());
            assertEquals(1, service.getAddressList(42L).size());
            for (long id : new long[]{2, 3, 4, 5}) {
                assertNull(service.getAddress(42L, id));
                assertThrows(ServiceException.class, () -> service.deleteAddress(42L, id));
                var update = new AppAddressUpdateReqVO();
                update.setId(id);
                update.setDefaultStatus(true);
                assertThrows(ServiceException.class, () -> service.updateAddress(42L, update));
            }
            assertEquals(2L, service.getDefaultUserAddress(43L).getId());
            service.deleteAddress(42L, 1L);
            assertNull(service.getAddress(42L, 1L));
            TenantContextHolder.setTenantId(12L);
            assertEquals(3L, service.getDefaultUserAddress(42L).getId());
            assertEquals(5L, service.getDefaultUserAddress(43L).getId());
            assertNull(service.getAddress(42L, 5L));
            assertNull(service.getAddress(43L, 2L));
        }
    }
}
