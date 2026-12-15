package cn.iocoder.yudao.module.trade.service.message;

import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.system.api.mail.MailSendApi;
import cn.iocoder.yudao.module.system.api.notify.NotifyMessageSendApi;
import cn.iocoder.yudao.module.system.api.sms.SmsSendApi;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import cn.iocoder.yudao.module.system.api.user.dto.AdminUserRespDTO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeLifecycleChannelSenderTest {

    @Test
    void onlyExplicitConfiguredChannelAndRecipientCanSend() {
        var member = mock(MemberUserApi.class);
        var admin = mock(AdminUserApi.class);
        var inbox = mock(NotifyMessageSendApi.class);
        var mail = mock(MailSendApi.class);
        var sms = mock(SmsSendApi.class);
        var sender = new TradeLifecycleChannelSender(member, admin, inbox, mail, sms);
        assertNull(sender.sendBuyer("SMS", "", 42L, Map.of()));
        assertNull(sender.sendAdmin("EMAIL", "configured", null, Map.of()));
        verifyNoInteractions(member, admin, inbox, mail, sms);

        var buyer = new MemberUserRespDTO();
        buyer.setStatus(0);
        when(member.getUser(42L)).thenReturn(buyer);
        assertNull(sender.sendBuyer("EMAIL", "configured", 42L, Map.of()));
        assertNull(sender.sendBuyer("SMS", "configured", 42L, Map.of()));
        verifyNoInteractions(mail, sms);
        sender.sendBuyer("INBOX", "trade_lifecycle_order_paid", 42L,
                Map.of("orderId", 101L, "orderNo", "TEST-101", "address", "never included"));
        verify(inbox).sendSingleMessageToMember(argThat(req -> req.getUserId().equals(42L)
                && req.getTemplateParams().equals(Map.of("orderId", 101L, "orderNo", "TEST-101"))));
        verifyNoMoreInteractions(inbox);

        var staff = new AdminUserRespDTO();
        staff.setStatus(0);
        staff.setEmail("fixture@example.invalid");
        when(admin.getUser(50L)).thenReturn(staff);
        sender.sendAdmin("EMAIL", "configured", 50L, Map.of());
        verify(mail).sendSingleMailToAdmin(argThat(req -> req.getUserId().equals(50L)
                && req.getToMails().equals(List.of("fixture@example.invalid"))));
        verifyNoMoreInteractions(mail);
        verifyNoInteractions(sms);
    }
}
