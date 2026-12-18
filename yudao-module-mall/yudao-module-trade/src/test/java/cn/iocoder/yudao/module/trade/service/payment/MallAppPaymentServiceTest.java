package cn.iocoder.yudao.module.trade.service.payment;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext;
import cn.iocoder.yudao.module.trade.dal.mysql.payment.MallAppPaymentMapper;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MallAppPaymentServiceTest {

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void sameTenantExactWalletBindingAndOldOrderSurviveChanges() {
        var db = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=FALSE", "sa", ""));
        db.execute("""
            CREATE TABLE promotion_mall_app(id BIGINT,tenant_id BIGINT,enabled BOOLEAN);
            CREATE TABLE trade_mall_app_pay_binding(tenant_id BIGINT,mall_app_id BIGINT,pay_app_id BIGINT,channel_id BIGINT,PRIMARY KEY(tenant_id,mall_app_id));
            CREATE TABLE pay_app(id BIGINT,tenant_id BIGINT,app_key VARCHAR,name VARCHAR,status INT,deleted INT,order_notify_url VARCHAR,refund_notify_url VARCHAR);
            CREATE TABLE pay_channel(id BIGINT,tenant_id BIGINT,app_id BIGINT,code VARCHAR,status INT,deleted INT);
            CREATE TABLE pay_order(id BIGINT,tenant_id BIGINT,app_id BIGINT,mall_app_id BIGINT,mall_channel_id BIGINT,user_id BIGINT,user_type INT,status INT,deleted INT,merchant_order_id VARCHAR);
            CREATE TABLE trade_order(id BIGINT,tenant_id BIGINT,pay_order_id BIGINT,user_id BIGINT,status INT,deleted INT);
            INSERT INTO promotion_mall_app VALUES(1,7,TRUE),(2,7,TRUE),(3,8,TRUE);
            INSERT INTO pay_app VALUES(10,7,'mall','legacy',0,0,'/order','/refund'),(11,7,'a','A',0,0,'/order','/refund'),
                (12,7,'b','B',0,0,'/order','/refund'),(13,8,'other','Other',0,0,'/order','/refund'),
                (14,7,'notshop','Unrelated',0,0,'/Order','/refund');
            INSERT INTO pay_channel VALUES(61,7,11,'wallet',0,0),(62,7,12,'wallet',0,0),(63,8,13,'wallet',0,0),
                (64,7,14,'wallet',0,0);
            INSERT INTO pay_order VALUES(100,7,11,1,61,50,1,0,0,'1000');
            INSERT INTO trade_order VALUES(1000,7,100,50,0,0);
            """);
        var config = new TradeOrderProperties();
        config.setPayAppKey("mall");
        var service = new MallAppPaymentService(new MallAppPaymentMapper(db),config);
        TenantContextHolder.setTenantId(7L);
        assertEquals(List.of(11L,12L),service.options().stream().map(MallAppPaymentService.Option::id).toList());
        assertThrows(ServiceException.class, () -> service.require(1));
        for (long invalid : new long[]{13,14}) assertThrows(ServiceException.class,
                () -> service.update(new MallAppPaymentService.Binding(1L, invalid, List.of("wallet"))));
        assertThrows(ServiceException.class,
                () -> service.update(new MallAppPaymentService.Binding(1L, 11L, List.of("wx_lite"))));
        service.update(new MallAppPaymentService.Binding(1L,11L,List.of("wallet")));
        var original = service.require(1);
        assertEquals(61L, original.channelId());
        service.update(new MallAppPaymentService.Binding(1L,12L,List.of("wallet")));
        assertEquals(62L,service.require(1).channelId());
        var request = new MockHttpServletRequest();
        MallPaymentAppContext.bind(request,1L);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertEquals(List.of("wallet"),service.channels(100L,50L).channelCodes());
        assertTrue(service.channels(100L,51L).channelCodes().isEmpty());
        MallPaymentAppContext.bind(request,2L);
        assertTrue(service.channels(100L,50L).channelCodes().isEmpty());
        MallPaymentAppContext.bind(request,1L);
        service.update(new MallAppPaymentService.Binding(1L,null,List.of()));
        assertThrows(ServiceException.class, () -> service.require(1));
        assertEquals(List.of("wallet"),service.channels(100L,50L).channelCodes());
        var wechat = org.mockito.Mockito.mock(cn.iocoder.yudao.module.pay.service.order.MallWechatPayment.class);
        var channels = org.mockito.Mockito.mock(cn.iocoder.yudao.module.pay.service.channel.PayChannelService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "wechat", wechat);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "payChannels", channels);
        org.mockito.Mockito.when(channels.getChannel(65L)).thenReturn(new cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO());
        org.mockito.Mockito.when(wechat.available(1L,65L,null)).thenReturn(true);
        db.update("INSERT INTO pay_channel VALUES (65,7,11,'wx_lite',0,0)");
        assertEquals(List.of("wallet","wx_lite"),service.options(1L).get(0).channelCodes());
        assertEquals(List.of("wallet"),service.options(2L).get(0).channelCodes());
        service.update(new MallAppPaymentService.Binding(1L,11L,List.of("wx_lite")));
        assertThrows(ServiceException.class, () -> service.require(1L));
        request.addHeader("terminal","10");
        assertEquals(65L,service.require(1L).channelId());
        assertEquals(List.of("wx_lite"),service.get(1L).channelCodes());
        assertEquals(List.of("wx_lite"),service.channels(null,50L).channelCodes());
        assertEquals(List.of("wallet"),service.channels(100L,50L).channelCodes());
        db.update("UPDATE pay_channel SET status=1 WHERE id=61");
        assertTrue(service.channels(100L,50L).channelCodes().isEmpty());
    }
}
