package cn.iocoder.yudao.module.statistics.service.operation;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.statistics.dal.mysql.operation.OperationReportMapper;
import cn.iocoder.yudao.module.statistics.controller.admin.operation.OperationReportController;
import org.springframework.mock.web.MockHttpServletResponse;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import net.sf.jsqlparser.expression.LongValue;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.*;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class OperationReportTest {
    private static final LocalDate A = LocalDate.of(2026, 3, 1);
    private static final LocalDate B = A.plusDays(1);
    private SqlSession session;
    private Statement sql;
    private OperationReportService service;

    @BeforeEach
    void init() throws Exception {
        TenantContextHolder.setTenantId(1L);
        var ds = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), ds));
        var plugin = new MybatisPlusInterceptor();
        plugin.addInnerInterceptor(new TenantLineInnerInterceptor(
                () -> new LongValue(TenantContextHolder.getRequiredTenantId())));
        config.addInterceptor(plugin);
        config.setLocalCacheScope(LocalCacheScope.STATEMENT);
        String path = "mapper/operation/OperationReportMapper.xml";
        try (InputStream xml = getClass().getClassLoader().getResourceAsStream(path)) {
            new XMLMapperBuilder(xml, config, path, config.getSqlFragments()).parse();
        }
        session = new SqlSessionFactoryBuilder().build(config).openSession();
        service = new OperationReportService(session.getMapper(OperationReportMapper.class), "mall");
        sql = session.getConnection().createStatement();
        sql.execute("""
            CREATE TABLE pay_app(id BIGINT,app_key VARCHAR(32),tenant_id BIGINT,deleted INT);
            CREATE TABLE trade_order(id BIGINT,pay_order_id BIGINT,user_id BIGINT,terminal INT,status INT,tenant_id BIGINT,deleted INT);
            CREATE TABLE pay_order(id BIGINT,app_id BIGINT,merchant_order_id VARCHAR(64),price BIGINT,status INT,
              success_time TIMESTAMP,channel_code VARCHAR(30),tenant_id BIGINT,deleted INT);
            CREATE TABLE pay_refund(id BIGINT,order_id BIGINT,app_id BIGINT,merchant_order_id VARCHAR(64),
              merchant_refund_id VARCHAR(64),refund_price BIGINT,status INT,success_time TIMESTAMP,tenant_id BIGINT,deleted INT);
            CREATE TABLE trade_order_item(id BIGINT,order_id BIGINT,spu_id BIGINT,sku_id BIGINT,spu_name VARCHAR(50),
              `count` INT,pay_price BIGINT,tenant_id BIGINT,deleted INT);
            CREATE TABLE trade_after_sale(id BIGINT,order_id BIGINT,order_item_Id BIGINT,pay_refund_id BIGINT,
              refund_price BIGINT,spu_id BIGINT,sku_id BIGINT,tenant_id BIGINT,deleted INT);
            INSERT INTO pay_app VALUES(1,'mall',1,0),(2,'wallet',1,0),(3,'mall',2,0);
            INSERT INTO trade_order VALUES(11,21,51,20,40,1,0),(12,22,51,20,30,1,0),(13,23,52,11,30,2,0),(14,21,51,20,10,1,0);
            INSERT INTO pay_order VALUES(21,1,'11',10000,20,'2026-03-01 00:00:00','test',1,0),
              (22,2,'12',2500,10,'2026-03-01','other',1,0),(23,3,'13',5400,10,'2026-03-01','test',2,0),
              (24,1,'99',9900,10,'2026-03-01','unbound',1,0);
            ALTER TABLE pay_order ADD mall_app_id BIGINT;
            ALTER TABLE pay_order ADD mall_channel_id BIGINT;
            INSERT INTO trade_order_item VALUES(31,11,61,71,'Sample A',1,3000,1,0),(32,11,62,72,'Sample B',2,7000,1,0);
            INSERT INTO pay_refund VALUES(41,21,1,'11','81',3000,10,'2026-03-02 23:59:59',1,0),
              (42,21,1,'11','82',2000,20,'2026-03-02',1,0),(43,21,1,'11','83',1000,10,'2026-03-02',2,0);
            INSERT INTO trade_after_sale VALUES(81,11,31,41,3000,61,71,1,0),(82,11,31,41,3000,61,71,2,0);
            """);
    }

    @AfterEach
    void close() throws Exception {
        TenantContextHolder.clear();
        if (sql != null) {
            sql.close();
        }
        if (session != null) {
            session.close();
        }
    }

    @Test
    void scopedPaymentAndRefundRequireAnExactTradeLink() throws Exception {
        sql.execute("UPDATE pay_order SET mall_app_id=80,mall_channel_id=90 WHERE id IN (22,24)");
        sql.execute("INSERT INTO pay_refund VALUES(44,22,2,'12','84',500,10,'2026-03-02',1,0)");
        var result = service.summary(A, B);
        assertEquals(2L, result.paidOrderCount());
        assertEquals(2L, result.refundCount());
        assertEquals(9000L, result.netAmount());
        sql.execute("UPDATE pay_order SET merchant_order_id='13' WHERE id=22");
        assertEquals(1L, service.summary(A, B).paidOrderCount());
        sql.execute("UPDATE pay_order SET merchant_order_id='12',mall_channel_id=NULL WHERE id=22");
        assertEquals(1L, service.summary(A, B).paidOrderCount());
    }

    @Test
    void cashDatesAndDimensions() {
        var s = service.summary(A, B.plusDays(1));
        assertEquals(1L, s.paidBuyerCount());
        assertEquals(1L, s.paidOrderCount());
        assertEquals(1L, s.refundCount());
        assertEquals(7000L, s.netAmount());
        assertEquals(10000L, s.daily().get(0).getNetAmount());
        assertEquals(-3000L, s.daily().get(1).getNetAmount());
        assertEquals(0L, s.daily().get(2).getNetAmount());
        assertEquals("20", s.terminals().get(0).getKey());
        assertEquals("test", s.channels().get(0).getKey());
        assertEquals(0L, s.unattributedRefundAmount());
        assertEquals(-3000L, service.summary(B, B).netAmount());
        assertEquals(0L, service.summary(A.minusDays(1), A.minusDays(1)).paidAmount());
    }

    @Test
    void pagedSnapshotsAndRefundOnlyDay() {
        var page = service.products(A, B, 1, 1);
        assertEquals(2L, page.getTotal());
        assertEquals(62L, page.getList().get(0).getSpuId());
        assertEquals(2L, page.getList().get(0).getSoldQuantity());
        assertEquals(0L, service.products(A, B, 2, 1).getList().get(0).getNetAmount());
        assertEquals(-3000L, service.export(B, B).get(0).getNetAmount());
        assertEquals(0L, service.export(B, B).get(0).getSoldQuantity());
    }

    @Test
    void duplicateOrMissingSaleDoesNotMultiplyRefund() throws Exception {
        sql.execute("INSERT INTO trade_after_sale VALUES(88,11,32,41,3000,62,72,1,0)");
        sql.execute("INSERT INTO pay_refund VALUES(44,21,1,'11','order-11',7000,10,'2026-03-02',1,0)");
        var s = service.summary(B, B);
        assertEquals(2L, s.refundCount());
        assertEquals(10000L, s.unattributedRefundAmount());
        assertEquals(-10000L, s.netAmount());
        assertTrue(service.export(B, B).isEmpty());
    }

    @Test
    void buyerIsDistinctAcrossDaysAndExcelHasWorksheet() throws Exception {
        sql.execute("INSERT INTO trade_order VALUES(15,25,51,11,10,1,0)");
        sql.execute("INSERT INTO pay_order(id,app_id,merchant_order_id,price,status,success_time,channel_code,tenant_id,deleted) VALUES(25,1,'15',1000,10,'2026-03-02','another',1,0)");
        var summary = service.summary(A, B);
        assertEquals(1L, summary.paidBuyerCount());
        assertEquals(2L, summary.paidOrderCount());
        assertEquals(2, summary.terminals().size());
        assertEquals(2, summary.channels().size());
        var response = new MockHttpServletResponse();
        new OperationReportController(service).export(A, B, response);
        assertTrue(response.getHeader("Content-Disposition").contains(".xlsx"));
        var file = Files.createTempFile("operation-report-", ".xlsx");
        try {
            Files.write(file, response.getContentAsByteArray());
            try (var zip = new ZipFile(file.toFile())) {
                assertNotNull(zip.getEntry("xl/worksheets/sheet1.xml"));
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void downloadsContainOnlyProductsFromCurrentTenant() throws Exception {
        sql.execute("INSERT INTO trade_order_item VALUES(33,13,63,73,'Tenant two only',1,5400,2,0)");
        assertEquals(List.of(62L, 61L),
                service.export(A, B).stream().map(OperationModels.Product::getSpuId).toList());
        TenantContextHolder.setTenantId(2L);
        assertEquals(5400L, service.summary(A, B).netAmount());
        assertEquals(List.of(63L),
                service.export(A, B).stream().map(OperationModels.Product::getSpuId).toList());
        var response = new MockHttpServletResponse();
        new OperationReportController(service).export(A, B, response);
        assertTrue(response.getHeader("Content-Disposition").contains(".xlsx"));
        var file = Files.createTempFile("tenant-operation-report-", ".xlsx");
        try {
            Files.write(file, response.getContentAsByteArray());
            try (var zip = new ZipFile(file.toFile())) {
                var contents = new StringBuilder();
                for (String name : List.of("xl/worksheets/sheet1.xml", "xl/sharedStrings.xml")) {
                    var entry = zip.getEntry(name);
                    if (entry != null) {
                        try (var stream = zip.getInputStream(entry)) {
                            contents.append(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
                        }
                    }
                }
                String xml = contents.toString();
                assertTrue(xml.contains("Tenant two only"));
                assertFalse(xml.contains("Sample A"));
                assertFalse(xml.contains("Sample B"));
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void refusesOversizedExportInsteadOfSilentlyTruncating() throws Exception {
        sql.execute("INSERT INTO trade_order_item SELECT x+100,11,x+100,100,'sample',1,1,1,0 FROM SYSTEM_RANGE(1,5000) AS seq(x)");
        assertThrows(ServiceException.class, () -> service.export(A, B));
    }

    @Test
    void hidingSettledOrderDoesNotRewriteCashHistory() throws Exception {
        sql.execute("UPDATE trade_order SET deleted=1 WHERE tenant_id=1 AND id=11");
        var summary = service.summary(A, B);
        assertEquals(10000L, summary.paidAmount());
        assertEquals(3000L, summary.refundAmount());
        assertEquals(-3000L, summary.daily().get(1).getNetAmount());
        assertEquals(7000L, service.export(A, B).stream().mapToLong(OperationModels.Product::getNetAmount).sum());
    }

    @Test
    void validateScope() {
        assertThrows(ServiceException.class, () -> service.summary(A, A.plusDays(90)));
        assertThrows(ServiceException.class, () -> service.summary(B, A));
        assertThrows(ServiceException.class, () -> service.products(A, B, 1, 0));
        assertThrows(ServiceException.class, () -> service.products(A, B, 1, 201));
        TenantContextHolder.clear();
        assertThrows(NullPointerException.class, () -> service.summary(A, B));
    }
}
