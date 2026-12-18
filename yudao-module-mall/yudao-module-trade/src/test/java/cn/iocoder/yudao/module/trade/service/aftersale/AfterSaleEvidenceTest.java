package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.AfterSaleController;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleEvidenceMapper;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.*;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

class AfterSaleEvidenceTest {
    private JdbcTemplate jdbc;
    private AfterSaleEvidenceService service;
    private TransactionTemplate tx;
    private MockMultipartFile png;

    @BeforeEach
    void prepare() throws Exception {
        var source = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        service = new AfterSaleEvidenceService(new AfterSaleEvidenceMapper(jdbc), tx);
        jdbc.execute("CREATE TABLE member_user(id BIGINT,tenant_id BIGINT,status INT,deleted INT)");
        jdbc.execute("CREATE TABLE trade_order(id BIGINT,tenant_id BIGINT,user_id BIGINT,deleted INT)");
        jdbc.execute("CREATE TABLE trade_order_item(id BIGINT,tenant_id BIGINT,user_id BIGINT,order_id BIGINT,deleted INT)");
        jdbc.execute("CREATE TABLE trade_after_sale(id BIGINT,tenant_id BIGINT,user_id BIGINT,order_item_id BIGINT,deleted INT)");
        jdbc.execute("""
                CREATE TABLE trade_after_sale_evidence(attachment_ref VARCHAR(41) PRIMARY KEY,tenant_id BIGINT,
                user_id BIGINT,order_item_id BIGINT,after_sale_id BIGINT,media_type VARCHAR(16),content BLOB,expires_at TIMESTAMP)
                """);
        jdbc.execute("INSERT INTO member_user VALUES(1,1,0,0),(2,1,0,0)");
        jdbc.execute("INSERT INTO trade_order VALUES(80,1,1,0)");
        jdbc.execute("INSERT INTO trade_order_item VALUES(90,1,1,80,0),(91,1,1,80,0)");
        jdbc.execute("INSERT INTO trade_after_sale VALUES(100,1,1,90,0),(101,1,1,90,0)");
        login(1, 1, 1);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", bytes);
        png = new MockMultipartFile("file", "test.jpg", "image/jpeg", bytes.toByteArray());
    }

    static void login(long id, long tenant, int type) {
        TenantContextHolder.setTenantId(tenant);
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(id).setTenantId(tenant).setUserType(type),
                new MockHttpServletRequest());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    void onlyBoundEvidenceVisibleToOwnerAndAuthorizedAdmin() throws Exception {
        var ref = service.upload(90, png).attachmentRef();
        assertTrue(ref.matches("evidence:[a-f0-9]{32}"));
        assertThrows(ServiceException.class, () -> service.memberContent(100, ref));
        assertThrows(ServiceException.class, () -> service.bind(1, 91, 100, List.of(ref)));
        tx.executeWithoutResult(status -> service.bind(1, 90, 100, List.of(ref)));
        assertThrows(ServiceException.class, () -> service.bind(1, 90, 101, List.of(ref)));
        var response = service.memberContent(100, ref);
        assertEquals("image/png", response.getHeaders().getContentType().toString());
        assertEquals("private, no-store", response.getHeaders().getCacheControl());
        assertThrows(ServiceException.class, () -> service.memberContent(101, ref));
        assertThrows(ServiceException.class, () -> service.adminContent(100, ref));
        login(2, 1, 1);
        assertThrows(ServiceException.class, () -> service.memberContent(100, ref));
        assertThrows(ServiceException.class, () -> service.upload(90, png));
        login(1, 2, 1);
        assertThrows(ServiceException.class, () -> service.memberContent(100, ref));
        assertThrows(ServiceException.class, () -> service.upload(90, png));
        login(2, 2, 2);
        assertThrows(ServiceException.class, () -> service.adminContent(100, ref));
        login(2, 1, 2);
        assertArrayEquals(response.getBody(), service.adminContent(100, ref).getBody());
        assertEquals("@ss.hasPermission('trade:after-sale:query')", AfterSaleController.class
                .getMethod("getEvidence", long.class, String.class).getAnnotation(PreAuthorize.class).value());
        jdbc.update("UPDATE trade_after_sale SET deleted=1");
        assertThrows(ServiceException.class, () -> service.adminContent(100, ref));
    }

    @Test
    void eachTenantCanReadItsOwnBoundEvidenceWithoutSharingWithOtherMembers() {
        jdbc.execute("INSERT INTO member_user VALUES(1,2,0,0),(2,2,0,0)");
        jdbc.execute("INSERT INTO trade_order VALUES(81,2,1,0)");
        jdbc.execute("INSERT INTO trade_order_item VALUES(92,2,1,81,0)");
        jdbc.execute("INSERT INTO trade_after_sale VALUES(102,2,1,92,0)");
        var first = service.upload(90, png).attachmentRef();
        tx.executeWithoutResult(status -> service.bind(1, 90, 100, List.of(first)));
        login(1, 2, 1);
        var second = service.upload(92, png).attachmentRef();
        tx.executeWithoutResult(status -> service.bind(1, 92, 102, List.of(second)));
        assertEquals(200, service.memberContent(102, second).getStatusCode().value());
        assertThrows(ServiceException.class, () -> service.memberContent(100, first));
        login(2, 2, 1);
        assertThrows(ServiceException.class, () -> service.memberContent(102, second));
        login(1, 1, 1);
        assertEquals(200, service.memberContent(100, first).getStatusCode().value());
        assertThrows(ServiceException.class, () -> service.memberContent(102, second));
        login(2, 1, 1);
        assertThrows(ServiceException.class, () -> service.memberContent(100, first));
    }

    @Test
    void invalidContentAndLegacyUrlsRejected() {
        assertThrows(ServiceException.class, () -> service.upload(90,
                new MockMultipartFile("file", "test.jpg", "image/jpeg", "not an image".getBytes())));
        assertThrows(ServiceException.class, () -> service.upload(90, new MockMultipartFile("file", new byte[5242881])));
        assertThrows(ServiceException.class, () -> AfterSaleEvidenceService.validate(List.of("https://example.invalid/a.png")));
        var ref = service.upload(90, png).attachmentRef();
        assertThrows(ServiceException.class, () -> AfterSaleEvidenceService.validate(List.of(ref, ref)));
        assertThrows(ServiceException.class, () -> AfterSaleEvidenceService.validate(Collections.nCopies(10, ref)));
    }

    @Test
    void quotaExpiryAndAtomicRollback() {
        var ref = service.upload(90, png).attachmentRef();
        assertThrows(ServiceException.class, () -> tx.executeWithoutResult(status ->
                service.bind(1, 90, 100, List.of(ref, "evidence:" + "f".repeat(32)))));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM trade_after_sale_evidence WHERE after_sale_id IS NOT NULL", Integer.class));
        for (int i = 1; i < 18; i++) service.upload(91, png);
        assertThrows(ServiceException.class, () -> service.upload(90, png));
        jdbc.update("UPDATE trade_after_sale_evidence SET expires_at='2020-01-01'");
        assertThrows(ServiceException.class, () -> service.bind(1, 90, 100, List.of(ref)));
        service.upload(90, png);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM trade_after_sale_evidence", Integer.class));
    }
}
