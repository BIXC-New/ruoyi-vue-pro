package cn.iocoder.yudao.module.trade.service.message;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.system.api.mail.MailSendApi;
import cn.iocoder.yudao.module.system.api.mail.dto.MailSendSingleToUserReqDTO;
import cn.iocoder.yudao.module.system.api.notify.NotifyMessageSendApi;
import cn.iocoder.yudao.module.system.api.notify.dto.NotifySendSingleToUserReqDTO;
import cn.iocoder.yudao.module.system.api.sms.SmsSendApi;
import cn.iocoder.yudao.module.system.api.sms.dto.send.SmsSendSingleToUserReqDTO;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Adapter only. The caller decides enabled channels/templates and supplies the event's tenant scope. */
@Service
@RequiredArgsConstructor
public class TradeLifecycleChannelSender {

    private static final Set<String> CHANNELS = Set.of("INBOX", "EMAIL", "SMS");
    private static final Set<String> PUBLIC_PARAMS = Set.of("orderId", "orderNo", "afterSaleId");
    private final MemberUserApi members;
    private final AdminUserApi admins;
    private final NotifyMessageSendApi inbox;
    private final MailSendApi mail;
    private final SmsSendApi sms;

    public Long sendBuyer(String channel, String templateCode, Long memberId, Map<String, Object> params) {
        if (!valid(channel, templateCode, memberId)) {
            return null;
        }
        var user = members.getUser(memberId);
        if (user == null || !CommonStatusEnum.isEnable(user.getStatus())) {
            return null;
        }
        return send(false, channel, templateCode, memberId, user.getMobile(), user.getEmail(), params);
    }

    public Long sendAdmin(String channel, String templateCode, Long adminId, Map<String, Object> params) {
        if (!valid(channel, templateCode, adminId)) {
            return null;
        }
        var user = admins.getUser(adminId);
        if (user == null || !CommonStatusEnum.isEnable(user.getStatus())) {
            return null;
        }
        return send(true, channel, templateCode, adminId, user.getMobile(), user.getEmail(), params);
    }

    private Long send(boolean admin, String channel, String code, Long userId, String mobile, String email,
                      Map<String, Object> params) {
        var safeParams = new HashMap<String, Object>();
        if (params != null) {
            params.forEach((key, value) -> {
                if (key != null && PUBLIC_PARAMS.contains(key) && ("orderNo".equals(key)
                        ? value instanceof String text && text.matches("[A-Za-z0-9_-]{1,64}")
                        : (value instanceof Long || value instanceof Integer) && ((Number) value).longValue() > 0)) {
                    safeParams.put(key, value);
                }
            });
        }
        return switch (channel) {
            case "INBOX" -> {
                var request = new NotifySendSingleToUserReqDTO().setUserId(userId)
                        .setTemplateCode(code).setTemplateParams(safeParams);
                yield admin ? inbox.sendSingleMessageToAdmin(request) : inbox.sendSingleMessageToMember(request);
            }
            case "EMAIL" -> {
                if (StrUtil.isBlank(email)) {
                    yield null;
                }
                var request = new MailSendSingleToUserReqDTO().setUserId(userId).setToMails(List.of(email))
                        .setTemplateCode(code).setTemplateParams(safeParams);
                yield admin ? mail.sendSingleMailToAdmin(request) : mail.sendSingleMailToMember(request);
            }
            case "SMS" -> {
                if (StrUtil.isBlank(mobile)) {
                    yield null;
                }
                var request = new SmsSendSingleToUserReqDTO().setUserId(userId).setMobile(mobile)
                        .setTemplateCode(code).setTemplateParams(safeParams);
                yield admin ? sms.sendSingleSmsToAdmin(request) : sms.sendSingleSmsToMember(request);
            }
            default -> null;
        };
    }

    private static boolean valid(String channel, String code, Long userId) {
        return channel != null && CHANNELS.contains(channel) && StrUtil.isNotBlank(code) && userId != null && userId > 0;
    }
}
