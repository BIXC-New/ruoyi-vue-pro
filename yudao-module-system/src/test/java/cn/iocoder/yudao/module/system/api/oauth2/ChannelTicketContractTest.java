package cn.iocoder.yudao.module.system.api.oauth2;

import cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.ReportChannelCookies;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.system.controller.admin.auth.AdminChannelTicketController;
import cn.iocoder.yudao.module.system.controller.admin.oauth2.vo.token.OAuth2AccessTokenRespVO;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2AccessTokenDO;
import cn.iocoder.yudao.module.system.dal.mysql.oauth2.OAuth2AccessTokenMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.*;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi.Audience.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChannelTicketContractTest {
    private static final int ADMIN = UserTypeEnum.ADMIN.getValue();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void transportAndReportContractsCheckLiveSession() {
        var sessions = mock(OAuth2AccessTokenMapper.class);
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String,String> values = mock(ValueOperations.class);
        Map<String,String> stored = new HashMap<>();
        when(redis.opsForValue()).thenReturn(values);
        when(redis.execute(any(org.springframework.data.redis.core.script.RedisScript.class),anyList())).thenReturn(1L);
        doAnswer(call -> {
            stored.put(call.getArgument(0), call.getArgument(1));
            return null;
        })
                .when(values).set(anyString(), anyString(), any(Duration.class));
        when(values.get(anyString())).thenAnswer(c -> stored.get((String)c.getArgument(0)));
        when(values.getAndDelete(anyString())).thenAnswer(c -> stored.remove((String)c.getArgument(0)));
        var active = new OAuth2AccessTokenDO().setId(55L).setUserId(6L).setUserType(ADMIN);
        active.setTenantId(3L);
        when(sessions.selectLiveSession(55L,3L,6L,ADMIN)).thenReturn(active);
        var service = new ChannelTicketService(sessions, redis);
        var ticket = service.issue(WS,55L,3L,6L,ADMIN);
        assertTrue(ticket.matches("[0-9a-f]{32}"));
        verify(values).set(endsWith(ticket), anyString(),eq(Duration.ofSeconds(45)));
        assertNull(service.redeem(SSE,ticket));
        assertEquals(55L, service.redeem(WS,ticket).getSessionId());
        assertNull(service.redeem(WS,ticket));
        var report = service.issue(JIMU,55L,3L,6L,ADMIN);
        verify(values).set(endsWith(report), anyString(),eq(Duration.ofMinutes(5)));
        assertNull(service.redeem(BI,report));
        assertNotNull(service.redeem(JIMU,report));
        assertNotNull(service.redeem(JIMU,report));
        when(sessions.selectLiveSession(55L,3L,6L,ADMIN)).thenReturn(null);
        assertNull(service.redeem(JIMU,report));
        assertFalse(service.active(55L,3L,6L,ADMIN));
        assertThrows(ServiceException.class,() -> service.issue(WS,55L,3L,6L,ADMIN));
        assertThrows(ServiceException.class,() -> service.issue(BI,55L,3L,6L,UserTypeEnum.MEMBER.getValue()));
    }

    @Test
    void reportCookieIsScopedAndAbsentFromResponseBody() {
        var api = mock(ChannelTicketApi.class);
        when(api.issue(BI,55L,3L,6L,ADMIN)).thenReturn("report-fixture");
        var controller = new AdminChannelTicketController(api, new MockEnvironment());
        var request = new MockHttpServletRequest("POST","/admin-api/system/auth/channel-ticket");
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(6L).setUserType(ADMIN)
                .setSessionId(55L).setTenantId(3L),request);
        var out = controller.issue(BI,request);
        assertEquals("no-store",out.getHeaders().getCacheControl());
        assertEquals("session.55",out.getBody().getData());
        List<String> cookies = out.getHeaders().get("Set-Cookie");
        assertEquals(2, cookies.size());
        assertTrue(cookies.get(0).contains("Path=/drag"));
        assertTrue(cookies.get(1).contains("Path=/jimubi"));
        for (String cookie : cookies) {
            assertTrue(cookie.contains("HttpOnly"));
            assertTrue(cookie.contains("Secure"));
            assertTrue(cookie.contains("SameSite=Strict"));
            assertTrue(cookie.contains("Max-Age=300"));
        }
        assertFalse(ReportChannelCookies.sameOrigin(request));
        request.addHeader("Sec-Fetch-Site","same-origin");
        assertTrue(ReportChannelCookies.sameOrigin(request));
        request.addHeader("Origin","https://other.example");
        assertFalse(ReportChannelCookies.sameOrigin(request));
        assertFalse(JsonUtils.toJsonString(out.getBody()).contains("report-fixture"));
    }

    @Test
    void metadataHasNoCredentialPropertiesAndUrlsDoNotAuthenticate() {
        var names = java.util.Arrays.stream(OAuth2AccessTokenRespVO.class.getDeclaredFields())
                .map(java.lang.reflect.Field::getName).toList();
        assertTrue(names.contains("id"));
        assertFalse(names.contains("accessToken"));
        assertFalse(names.contains("refreshToken"));
        var request = new MockHttpServletRequest("GET","/profile");
        request.setParameter("token","query-fixture");
        assertNull(SecurityFrameworkUtils.obtainAuthorization(request,"Authorization","token"));
        request.addHeader("Authorization","Bearer header-fixture");
        assertEquals("header-fixture",SecurityFrameworkUtils.obtainAuthorization(request,"Authorization","token"));
    }
}
