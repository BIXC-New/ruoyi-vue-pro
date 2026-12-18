package cn.iocoder.yudao.module.pay.service.order;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.dal.mysql.order.MallWechatAppMapper;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MallWechatPaymentTest {
    @AfterEach
    void reset() {
        TenantContextHolder.clear();
    }

    @Test
    void exactMiniAppAndMerchantOrNoExchange() throws Exception {
        TenantContextHolder.setTenantId(7L);
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), eq(String.class), eq(7L), eq(1L))).thenReturn(List.of("wxA"));
        var env = new MockEnvironment()
                .withProperty("yudao.pay.mall-wechat.session.url","https://api.weixin.qq.com/sns/jscode2session")
                .withProperty("yudao.pay.mall-wechat.session.connect-timeout-ms","3000")
                .withProperty("yudao.pay.mall-wechat.session.request-timeout-ms","5000")
                .withProperty("yudao.pay.mall-wechat.7.1.app-id", "wxA")
                .withProperty("yudao.pay.mall-wechat.7.1.secret", "fixture")
                .withProperty("yudao.pay.mall-wechat.7.1.channels.10.mch-id", "123");
        var gate = spy(new MallWechatPayment(new MallWechatAppMapper(jdbc), env));
        var wx = new WxPayClientConfig();
        wx.setApiVersion("v3");
        wx.setAppId("wxA");
        wx.setMchId("123");
        wx.setPrivateKeyContent("k");
        wx.setApiV3Key("k");
        wx.setCertSerialNo("s");
        wx.setPublicKeyId("p");
        wx.setPublicKeyContent("c");
        for (String endpoint : List.of("", "https://invalid.example/sns/jscode2session",
                "https://api.weixin.qq.com:444/sns/jscode2session", "https://api.weixin.qq.com/sns/other",
                "https://u@api.weixin.qq.com/sns/jscode2session", "http://api.weixin.qq.com/sns/jscode2session",
                "https://api.weixin.qq.com/sns/jscode2session?bad=1")) {
            env.setProperty("yudao.pay.mall-wechat.session.url",endpoint);
            var invalid = spy(new MallWechatPayment(new MallWechatAppMapper(jdbc),env));
            assertThrows(ServiceException.class, () -> invalid.payer(1,10,wx,"fresh"));
            verify(invalid,never()).exchange(any(),any(),any());
        }
        doReturn("server_openid").doThrow(new IllegalStateException("fixture")).when(gate)
                .exchange("wxA", "fixture", "fresh");
        assertFalse(gate.available(2,10,wx));
        assertFalse(gate.available(1,11,wx));
        wx.setAppId("wxB");
        assertFalse(gate.available(1,10,wx));
        wx.setAppId("wxA");
        wx.setMchId("456");
        assertThrows(ServiceException.class, () -> gate.payer(1,10,wx,"fresh"));
        wx.setMchId("123");
        assertThrows(ServiceException.class, () -> gate.payer(1,10,wx,""));
        verify(gate, never()).exchange(any(),any(),any());
        assertEquals(Map.of("openid","server_openid"), gate.payer(1,10,wx,"fresh"));
        assertThrows(ServiceException.class, () -> gate.payer(1,10,wx,"fresh"));
        TenantContextHolder.setTenantId(8L);
        assertFalse(gate.available(1,10,wx));
    }
}
