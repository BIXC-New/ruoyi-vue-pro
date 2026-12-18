package cn.iocoder.yudao.module.system.api.oauth2;

import cn.iocoder.yudao.framework.common.biz.system.oauth2.*;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.dto.OAuth2AccessTokenCheckRespDTO;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.config.SecurityProperties;
import cn.iocoder.yudao.framework.security.core.filter.TokenAuthenticationFilter;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.concurrent.atomic.AtomicInteger;
import static cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi.Audience.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChannelFilterEntryPointTest {
    private final ChannelTicketApi tickets = mock(ChannelTicketApi.class);
    private final OAuth2TokenCommonApi oauth = mock(OAuth2TokenCommonApi.class);
    private final TokenAuthenticationFilter filter = new TokenAuthenticationFilter(new SecurityProperties(), null, oauth,
            new MockEnvironment().withProperty("yudao.websocket.path","/infra/ws"));

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(filter, "channelTickets", tickets);
    }
    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }
    private OAuth2AccessTokenCheckRespDTO admin() {
        return new OAuth2AccessTokenCheckRespDTO().setSessionId(205L).setUserId(46L).setTenantId(1L)
                .setUserType(UserTypeEnum.ADMIN.getValue());
    }

    @Test
    void wsTicketOnConfiguredRouteEstablishesScopedPrincipal() throws Exception {
        when(tickets.redeem(WS,"ws-handshake")).thenReturn(admin());
        MockHttpServletRequest req = new MockHttpServletRequest("GET","/infra/ws");
        req.addParameter("ticket","ws-handshake");
        AtomicInteger called = new AtomicInteger();
        filter.doFilter(req,new MockHttpServletResponse(),(q,r) -> {
            assertEquals(205L,SecurityFrameworkUtils.getLoginUser().getSessionId());
            called.incrementAndGet();
        });
        assertEquals(1,called.get());
        verify(tickets).redeem(WS,"ws-handshake");
        verifyNoInteractions(oauth);
    }

    @Test
    void genericRouteDoesNotInterpretChannelParameters() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET","/admin-api/profile");
        req.addParameter("ticket","ws-handshake");
        req.addParameter("token","public-id");
        filter.doFilter(req,new MockHttpServletResponse(),(q,r) -> assertNull(SecurityFrameworkUtils.getLoginUser()));
        verifyNoInteractions(tickets,oauth);
    }

    @Test
    void sdkNestedRequestUsesEngineCookieAndMissingCookieFailsClosed() throws Exception {
        when(tickets.redeem(BI,"bi-cookie")).thenReturn(admin());
        MockHttpServletRequest nested = new MockHttpServletRequest("GET","/jimubi/ui/component.js");
        nested.addHeader("Sec-Fetch-Site","same-origin");
        nested.setCookies(new Cookie("mx_report_bi","bi-cookie"));
        nested.addParameter("token","session.205");
        filter.doFilter(nested,new MockHttpServletResponse(),(q,r)->assertEquals(46L,SecurityFrameworkUtils.getLoginUserId()));
        SecurityContextHolder.clearContext();
        MockHttpServletRequest missing = new MockHttpServletRequest("GET","/drag/list");
        missing.addParameter("token","session.205");
        var denied = new MockHttpServletResponse();
        filter.doFilter(missing,denied,(q,r)->fail("report should require an active grant"));
        assertEquals(403,denied.getStatus());
        verifyNoInteractions(oauth);
    }
}
