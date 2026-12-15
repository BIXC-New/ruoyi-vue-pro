package cn.iocoder.yudao.module.pay.service.wallet;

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

import cn.iocoder.yudao.module.pay.dal.mysql.wallet.PayWalletMapper;
import cn.iocoder.yudao.module.pay.dal.mysql.wallet.PayWalletTransactionMapper;
import java.time.LocalDateTime;
import static cn.iocoder.yudao.module.pay.controller.app.wallet.vo.transaction.AppPayWalletTransactionPageReqVO.TYPE_INCOME;

import static org.junit.jupiter.api.Assertions.*;

class WalletTenantAuthorizationTest {
    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    void queriesAndActionsRespectTenantAndOwner() throws Exception {
        TenantContextHolder.setTenantId(11L);
        var source = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=FALSE", "sa", "");
        var config = new MybatisConfiguration(new Environment("fixture", new JdbcTransactionFactory(), source));
        config.setLocalCacheScope(LocalCacheScope.STATEMENT);
        var plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantDatabaseInterceptor(new TenantProperties())));
        config.addInterceptor(plugins);

        config.addMapper(PayWalletMapper.class);
        config.addMapper(PayWalletTransactionMapper.class);
        try (var session = new MybatisSqlSessionFactoryBuilder().build(config).openSession();
             var statement = session.getConnection().createStatement()) {
            statement.execute("""
                CREATE TABLE pay_wallet(id BIGINT PRIMARY KEY,user_id BIGINT,user_type INT,tenant_id BIGINT,balance INT,
                    freeze_price INT,total_expense INT,total_recharge INT,creator VARCHAR(32),updater VARCHAR(32),
                    create_time TIMESTAMP,update_time TIMESTAMP,deleted BOOLEAN);
                INSERT INTO pay_wallet(id,user_id,user_type,tenant_id,balance,deleted) VALUES
                   (1,42,1,11,100,FALSE),(2,43,1,11,200,FALSE),(3,42,1,12,300,FALSE),
                   (4,42,2,11,400,FALSE),(5,42,1,11,500,TRUE);
                CREATE TABLE pay_wallet_transaction(id BIGINT PRIMARY KEY,wallet_id BIGINT,tenant_id BIGINT,
                    price INT,create_time TIMESTAMP,deleted BOOLEAN);
                INSERT INTO pay_wallet_transaction VALUES (1,1,11,100,'2025-01-02 10:00:00',FALSE),
                   (2,2,11,200,'2025-01-02 10:00:00',FALSE),
                   (3,1,12,300,'2025-01-02 10:00:00',FALSE),
                   (4,1,11,400,'2025-01-02 10:00:00',TRUE);
                """);
            var wallets = session.getMapper(PayWalletMapper.class);
            assertEquals(1L, wallets.selectByUserIdAndType(42L, 1).getId());
            assertEquals(2L, wallets.selectByUserIdAndType(43L, 1).getId());
            assertEquals(4L, wallets.selectByUserIdAndType(42L, 2).getId());
            assertNull(wallets.selectById(3L));
            var tx = session.getMapper(PayWalletTransactionMapper.class);
            var range = new LocalDateTime[]{LocalDateTime.of(2025,1,1,0,0), LocalDateTime.of(2025,1,3,0,0)};
            assertEquals(100, tx.selectPriceSum(1L, TYPE_INCOME, range));
            TenantContextHolder.setTenantId(12L);
            assertEquals(3L, wallets.selectByUserIdAndType(42L, 1).getId());
            assertEquals(300, tx.selectPriceSum(1L, TYPE_INCOME, range));
        }
    }
}
