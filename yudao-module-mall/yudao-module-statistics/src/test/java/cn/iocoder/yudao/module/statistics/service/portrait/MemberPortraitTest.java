package cn.iocoder.yudao.module.statistics.service.portrait;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.statistics.controller.admin.portrait.MemberPortraitController;
import cn.iocoder.yudao.module.statistics.dal.mysql.portrait.MemberPortraitMapper;
import cn.iocoder.yudao.module.statistics.service.portrait.PortraitModels.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import net.sf.jsqlparser.expression.LongValue;
import org.junit.jupiter.api.Test;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.security.access.prepost.PreAuthorize;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class MemberPortraitTest {

    @Test
    void requiresBothMemberPermissions() {
        var expression = new SpelExpressionParser().parseExpression(
                MemberPortraitController.class.getAnnotation(PreAuthorize.class).value());
        for (int mask = 0; mask < 4; mask++) {
            var context = new StandardEvaluationContext();
            var permissions = new Permissions(mask);
            context.setBeanResolver((ctx, name) -> "ss".equals(name) ? permissions : null);
            assertEquals(mask == 3, expression.getValue(context, Boolean.class));
        }
    }

    public record Permissions(int mask) {
        public boolean hasPermission(String key) {
            return switch (key) {
                case "statistics:member:query" -> (mask & 1) != 0;
                case "member:user:query" -> (mask & 2) != 0;
                default -> false;
            };
        }
    }

    @Test
    void tenantBoundHistoricalPurchasesAndRefunds() throws Exception {
        var data = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:portrait;MODE=MySQL", "sa", "");
        var config = new Configuration(new Environment("portrait", new JdbcTransactionFactory(), data));
        var plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new TenantLineInnerInterceptor(() -> new LongValue(1)));
        config.addInterceptor(plugins);
        String path = "/mapper/portrait/MemberPortraitMapper.xml";
        try (var xml = getClass().getResourceAsStream(path)) {
            new XMLMapperBuilder(xml, config, path, config.getSqlFragments()).parse();
        }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession();
             var stmt = session.getConnection().createStatement()) {
            stmt.execute("""
                    CREATE TABLE member_user(id BIGINT, nickname VARCHAR, create_time TIMESTAMP DEFAULT '2024-01-01',
                      tenant_id BIGINT, deleted INT, birthday TIMESTAMP, sex INT);
                    INSERT INTO member_user(id,nickname,tenant_id,deleted) VALUES
                      (1,'A',1,0),(2,'B',1,0),(3,'C',1,0),(4,'D',1,0),(5,'E',1,0),(6,'F',2,0),(7,'G',1,1);
                    UPDATE member_user SET birthday='2000-02-29 18:45:00', sex=2 WHERE id=2;
                    UPDATE member_user SET birthday='1991-01-01', sex=1 WHERE id IN (6,7);
                    CREATE TABLE trade_order(id BIGINT, user_id BIGINT, tenant_id BIGINT, deleted INT,
                      pay_order_id BIGINT, pay_status INT, pay_price INT, pay_time TIMESTAMP, status INT);
                    INSERT INTO trade_order VALUES
                      (1,1,1,0,1,0,100,'2025-04-01',40),(2,1,2,0,2,1,100,'2025-04-01',40),
                      (3,1,1,1,3,0,100,'2025-04-01',40),(4,1,1,0,4,1,0,'2025-04-01',40),
                      (5,2,1,1,5,1,100,'2025-03-02',40),(6,3,1,0,6,1,100,'2025-01-01',20),
                      (7,4,1,0,7,1,100,'2024-12-31 23:59:59',20),
                      (8,5,1,0,8,1,50,'2025-03-31',20),(9,5,1,0,9,1,60,'2025-03-31',20);
                    CREATE TABLE pay_order(id BIGINT, app_id BIGINT, tenant_id BIGINT, deleted INT, merchant_order_id VARCHAR);
                    INSERT INTO pay_order VALUES (5,1,1,0,'5'),(6,2,1,0,'6');
                    ALTER TABLE pay_order ADD mall_app_id BIGINT;
                    ALTER TABLE pay_order ADD mall_channel_id BIGINT;
                    CREATE TABLE pay_app(id BIGINT, tenant_id BIGINT, deleted INT, app_key VARCHAR);
                    INSERT INTO pay_app VALUES (1,1,0,'mall'),(2,1,0,'external');
                    CREATE TABLE pay_refund(order_id BIGINT, app_id BIGINT, tenant_id BIGINT, deleted INT,
                      merchant_order_id VARCHAR, status INT, success_time TIMESTAMP, refund_price BIGINT);
                    INSERT INTO pay_refund VALUES (5,1,1,0,'5',10,'2025-03-04',70),(5,1,1,0,'5',10,'2025-03-05',30),
                      (5,1,2,0,'5',10,'2025-03-04',40),(5,1,1,0,'5',20,'2025-03-04',10),
                      (5,1,1,0,'99',10,'2025-03-04',99),(6,2,1,0,'6',10,'2025-03-04',60);
                    """);
            var mapper = session.getMapper(MemberPortraitMapper.class);
            var now = LocalDateTime.of(2025, 4, 1, 0, 0);
            var q = new Query(1, "mall", now, now.minusDays(30), now.minusDays(90), null, null);
            assertEquals(5, mapper.count(q));
            assertEquals(5, mapper.groups(q).size());
            var rows = mapper.page(q, 0, 10);
            assertEquals(5, rows.size());
            assertEquals(Segment.ACTIVE, rows.get(0).getSegment());
            assertEquals(Segment.INACTIVE, rows.get(1).getSegment());
            assertEquals(Segment.DORMANT, rows.get(2).getSegment());
            assertEquals(0, rows.get(2).getRefundAmount());
            // 会员从前台删掉的全退订单仍是一次实付，支付与退款事实均保留。
            assertEquals(Segment.NEW, rows.get(3).getSegment());
            assertEquals(1, rows.get(3).getPaidOrderCount());
            assertEquals(100, rows.get(3).getPaidAmount());
            assertEquals(100, rows.get(3).getRefundAmount());
            assertEquals(0, rows.get(3).getNetAmount());
            assertEquals(Segment.NO_PURCHASE, rows.get(4).getSegment());
            var filter = new Query(1, "mall", now, q.thirtyDays(), q.ninetyDays(), null, "NEW");
            assertEquals(1, mapper.count(filter));
            assertEquals(2L, mapper.page(filter, 0, 1).get(0).getUserId());
            var service = new MemberPortraitService(mapper, "mall", "Asia/Shanghai");
            TenantContextHolder.setTenantId(1L);
            assertThrows(ServiceException.class, () -> service.get(6L));
            assertThrows(ServiceException.class, () -> service.get(7L));
            assertNull(service.get(1L).getBirthday());
            assertNull(service.get(1L).getSex());
            var detail = service.get(2L);
            assertEquals(java.time.LocalDate.of(2000, 2, 29), detail.getBirthday());
            assertEquals(2, detail.getSex());
            var json = new com.fasterxml.jackson.databind.ObjectMapper()
                    .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
            assertEquals("2000-02-29", json.valueToTree(detail).path("birthday").asText());
            assertEquals(100, detail.getRecentOrders().get(0).getRefundAmount());
            assertNull(mapper.profile(new Query(1, "mall", now, q.thirtyDays(), q.ninetyDays(), 6L, null)));
            assertNull(mapper.profile(new Query(1, "mall", now, q.thirtyDays(), q.ninetyDays(), 7L, null)));
            assertEquals(Row.class, service.page(1, 1, null, 2L).getList().get(0).getClass());
            assertThrows(NoSuchMethodException.class, () -> Row.class.getMethod("getBirthday"));
            assertThrows(NoSuchMethodException.class, () -> Row.class.getMethod("getSex"));
            assertEquals(9L, service.get(5L).getRecentOrders().get(0).getOrderId());
            try (var update = session.getConnection().createStatement()) {
                update.execute("UPDATE pay_order SET mall_app_id=80,mall_channel_id=90 WHERE id=6");
            }
            session.clearCache();
            assertEquals(60, mapper.page(q, 0, 10).stream()
                    .filter(row -> row.getUserId() == 3L).findFirst().orElseThrow().getRefundAmount());

        } finally {
            TenantContextHolder.clear();
        }
    }
}
