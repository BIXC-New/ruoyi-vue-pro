package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.framework.tenant.config.TenantProperties;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.db.TenantDatabaseInterceptor;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleServiceImpl;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.jdbc.ScriptRunner;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.LocalCacheScope;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Exercises the production service + tenant-intercepted mappers without calling external carriers. */
class TradeTenantAuthorizationTest {

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    void orderItemsTrackingAndAfterSalesRemainScopedToTenantAndOwner() throws Exception {
        var dataSource = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE", "sa", "");
        var configuration = new MybatisConfiguration(new Environment("fixture", new JdbcTransactionFactory(), dataSource));
        configuration.setLocalCacheScope(LocalCacheScope.STATEMENT);
        var plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantDatabaseInterceptor(new TenantProperties())));
        configuration.addInterceptor(plugins);
        configuration.addMapper(TradeOrderMapper.class);
        configuration.addMapper(TradeOrderItemMapper.class);
        configuration.addMapper(AfterSaleMapper.class);
        try (var session = new MybatisSqlSessionFactoryBuilder().build(configuration).openSession();
             var sql = session.getConnection().createStatement();
             var schema = new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/sql/create_tables.sql")), StandardCharsets.UTF_8)) {
            var script = new ScriptRunner(session.getConnection());
            script.setLogWriter(null);
            script.setStopOnError(true);
            script.runScript(schema);
            for (String table : new String[]{"trade_order", "trade_order_item", "trade_after_sale"}) {
                sql.execute("ALTER TABLE " + table + " ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 0");
            }
            for (long tenant : new long[]{1, 2}) {
                for (long user : new long[]{7, 8}) {
                    long id = fixtureId(tenant, user);
                    sql.execute(("INSERT INTO trade_order(id,tenant_id,user_id,no,type,terminal,user_ip,status,product_count,"
                            + "pay_status,discount_price,delivery_price,adjust_price,pay_price,delivery_type,receiver_name,"
                            + "receiver_mobile,receiver_area_id,receiver_detail_address,coupon_id,coupon_price,point_price)"
                            + " VALUES(%d,%d,%d,'fixture',0,0,'fixture',0,1,FALSE,0,0,0,100,1,'fixture','fixture',1,'fixture',0,0,0)")
                            .formatted(id, tenant, user));
                    sql.execute(("INSERT INTO trade_order_item(id,tenant_id,user_id,order_id,spu_id,spu_name,sku_id,\"count\","
                            + "price,discount_price,pay_price,after_sale_status) VALUES(%d,%d,%d,%d,1,'fixture',1,1,100,0,100,0)")
                            .formatted(id, tenant, user, id));
                    sql.execute(("INSERT INTO trade_after_sale(id,tenant_id,user_id,no,status,type,way,apply_reason,order_id,"
                            + "order_no,order_item_id,spu_id,spu_name,sku_id,\"count\",refund_price)"
                            + " VALUES(%d,%d,%d,'fixture',0,0,0,'fixture',%d,'fixture',%d,1,'fixture',1,1,100)")
                            .formatted(id, tenant, user, id, id));
                }
            }
            var orders = new TradeOrderQueryServiceImpl();
            var express = mock(DeliveryExpressService.class);
            var sales = new AfterSaleServiceImpl();
            ReflectionTestUtils.setField(orders, "tradeOrderMapper", session.getMapper(TradeOrderMapper.class));
            ReflectionTestUtils.setField(orders, "tradeOrderItemMapper", session.getMapper(TradeOrderItemMapper.class));
            ReflectionTestUtils.setField(orders, "deliveryExpressService", express);
            ReflectionTestUtils.setField(sales, "tradeAfterSaleMapper", session.getMapper(AfterSaleMapper.class));

            for (long tenant : new long[]{1, 2}) {
                TenantContextHolder.setTenantId(tenant);
                for (long user : new long[]{7, 8}) {
                    long own = fixtureId(tenant, user);
                    assertEquals(own, orders.getOrder(user, own).getId());
                    assertEquals(own, orders.getOrderItem(user, own).getId());
                    assertEquals(own, sales.getAfterSale(user, own).getId());
                    assertTrue(orders.getExpressTrackList(own, user).isEmpty());
                    for (long other : new long[]{fixtureId(tenant, 15 - user), fixtureId(3 - tenant, user),
                            fixtureId(3 - tenant, 15 - user)}) {
                        assertNull(orders.getOrder(user, other));
                        assertNull(orders.getOrderItem(user, other));
                        assertNull(sales.getAfterSale(user, other));
                        assertServiceException(() -> orders.getExpressTrackList(other, user), ORDER_NOT_FOUND);
                    }
                }
            }
            verifyNoInteractions(express);
        }
    }

    private static long fixtureId(long tenant, long user) {
        return tenant * 100 + user;
    }
}
