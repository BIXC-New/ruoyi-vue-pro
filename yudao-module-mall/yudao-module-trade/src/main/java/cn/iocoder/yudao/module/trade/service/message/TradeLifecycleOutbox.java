package cn.iocoder.yudao.module.trade.service.message;

import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.system.api.notify.NotifyMessageSendApi;
import cn.iocoder.yudao.module.trade.dal.mysql.message.TradeLifecycleOutboxMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@Slf4j
public class TradeLifecycleOutbox {
    @Resource
    private TradeLifecycleOutboxMapper outboxMapper;
    @Resource
    private Environment environment;
    @Resource
    private TransactionTemplate transaction;
    @Resource
    private NotifyMessageSendApi notify;
    @Resource
    private TradeLifecycleChannelSender sender;

    public void append(TradeLifecycleEvent event) {
        if (event.tenantId() == null) {
            log.warn("Trade lifecycle {} order {} skipped: no tenant context", event.type(), event.orderId());
            return;
        }
        insert(event, event.memberId() == null ? 0L : event.memberId(), "ROUTE", "", "PENDING");
    }

    private void insert(TradeLifecycleEvent event, long recipient, String channel, String template, String status) {
        outboxMapper.insertEvent(event.type().name(), event.tenantId(), event.subjectId(), event.orderId(),
                event.orderNo(), event.afterSaleId(), event.memberId(), event.incidentId(), recipient, channel,
                template, status);
    }

    @Scheduled(fixedDelay = 10_000, initialDelay = 30_000)
    public void deliverBatch() {
        List<Long> ids = outboxMapper.selectPendingIds();
        for (Long id : ids) {
            try {
                Task external = transaction.execute(tx -> process(id));
                if (external != null) {
                    submitExternal(external);
                }
            } catch (RuntimeException ex) {
                // 仅本地事务失败可有限次重试，不记录用户数据或第三方响应正文。
                log.warn("Trade lifecycle task {} failed ({})", id, ex.getClass().getSimpleName());
                outboxMapper.postponeAfterFailure(id);
                outboxMapper.selectFailedIncidents(id)
                        .forEach(incident -> refreshIncident(incident.tenantId(), incident.incidentId()));
            }
        }
    }

    private Task process(long id) {
        var rows = outboxMapper.lockPending(id);
        if (rows.isEmpty()) {
            return null;
        }
        var row = rows.get(0);
        var event = new TradeLifecycleEvent(TradeLifecycleEvent.Type.valueOf(row.eventType()), row.tenantId(),
                row.orderId(), row.orderNo(), row.afterSaleId(), row.memberId(), row.incidentId());
        Task task = new Task(id, event, row.recipientId(), row.channel(), row.templateCode());
        return TenantUtils.execute(task.event().tenantId(), () -> {
            if ("ROUTE".equals(task.channel())) {
                status(task, route(task.event()) ? "EXPANDED" : "BLOCKED", null);
            } else if (task.channel().startsWith("INBOX_")) {
                Long messageId = send(task);
                status(task, messageId == null ? "BLOCKED" : "SENT", messageId);
            } else {
                if (effectiveTemplate(task).isEmpty() || !recipientAllowed(task)) {
                    status(task, "BLOCKED", null);
                    return null;
                }
                // 先提交不再自动重试的状态，再向第三方发送，避免超时后重复通知。
                status(task, "UNKNOWN", null);
                return task;
            }
            return null;
        });
    }

    private boolean route(TradeLifecycleEvent event) {
        String name = event.type().name().toLowerCase(Locale.ROOT);
        String buyerTemplate = "trade_lifecycle_" + name + "_buyer";
        String adminTemplate = "trade_lifecycle_" + name + "_admin";
        if (event.memberId() != null) {
            insert(event, event.memberId(), "INBOX_BUYER", buyerTemplate, "PENDING");
            if (event.type() == TradeLifecycleEvent.Type.ORDER_PAID
                    || event.type() == TradeLifecycleEvent.Type.AFTER_SALE_REFUNDED) {
                optional(event, event.memberId(), name, "buyer", false);
            }
        }
        if (!event.type().forAdmin()) {
            return true;
        }
        List<Long> users = notify.getAdminRecipientIds(adminTemplate);
        if (users.isEmpty()) {
            log.warn("Trade lifecycle {} order {} incident {} blocked: no configured recipient roles",
                    event.type(), event.orderId(), event.incidentId());
            return false;
        }
        for (Long user : users) {
            insert(event, user, "INBOX_ADMIN", adminTemplate, "PENDING");
            optional(event, user, name, "admin", event.incidentId() != null);
        }
        return true;
    }

    private void optional(TradeLifecycleEvent event, long recipient, String name, String audience, boolean requireEmail) {
        String key = "yudao.trade.lifecycle." + name + "." + audience + ".";
        for (String channel : List.of("EMAIL", "SMS")) {
            String code = environment.getProperty(key + channel.toLowerCase(Locale.ROOT), "").trim();
            if (!code.isEmpty() || (requireEmail && "EMAIL".equals(channel))) {
                insert(event, recipient, channel + "_" + audience.toUpperCase(Locale.ROOT), code,
                        code.isEmpty() ? "BLOCKED" : "PENDING");
            }
        }
    }

    private void submitExternal(Task task) {
        try {
            Long id = TenantUtils.execute(task.event().tenantId(), () -> send(task));
            status(task, id == null ? "BLOCKED" : "SUBMITTED", id);
        } catch (RuntimeException ex) {
            log.warn("Trade lifecycle external task {} submission uncertain ({})",
                    task.id(), ex.getClass().getSimpleName());
        }
    }

    private Long send(Task task) {
        var event = task.event();
        if (!recipientAllowed(task)) {
            return null;
        }
        String template = effectiveTemplate(task);
        if (template.isEmpty()) {
            return null;
        }
        Map<String, Object> params = new HashMap<>();
        params.put("orderId", event.orderId());
        params.put("orderNo", event.orderNo());
        if (event.afterSaleId() != null) {
            params.put("afterSaleId", event.afterSaleId());
        }
        String channel = task.channel().split("_", 2)[0];
        return task.channel().endsWith("_ADMIN") ? sender.sendAdmin(channel, template, task.recipient(), params)
                : sender.sendBuyer(channel, template, task.recipient(), params);
    }

    private String effectiveTemplate(Task task) {
        if (!task.template().isEmpty() || task.event().incidentId() == null) {
            return task.template();
        }
        return environment.getProperty("yudao.trade.lifecycle.auto_delivery_failed.admin.email", "").trim();
    }

    private boolean recipientAllowed(Task task) {
        if (!task.channel().endsWith("_ADMIN")) {
            return java.util.Objects.equals(task.event().memberId(), task.recipient());
        }
        String roleTemplate = "trade_lifecycle_" + task.event().type().name().toLowerCase(Locale.ROOT) + "_admin";
        return notify.getAdminRecipientIds(roleTemplate).contains(task.recipient());
    }

    public boolean retryBlockedIncident(long tenantId, long incidentId) {
        return outboxMapper.retryUnsentIncident(tenantId, incidentId) > 0;
    }

    private void status(Task task, String status, Long sendId) {
        outboxMapper.updateStatus(task.id(), status, sendId);
        if (task.event().incidentId() != null) {
            refreshIncident(task.event().tenantId(), task.event().incidentId());
        }
    }

    public void refreshIncident(long tenant, long incidentId) {
        List<String> states = outboxMapper.selectIncidentStates(tenant, incidentId);
        String status = states.contains("UNKNOWN") ? "UNKNOWN"
                : states.contains("BLOCKED") || states.contains("FAILED") ? "BLOCKED"
                : states.contains("PENDING") ? "QUEUED"
                : states.contains("SUBMITTED") ? "SUBMITTED" : "SENT";
        outboxMapper.updateIncidentStatus(tenant, incidentId, status);
    }

    record Task(long id, TradeLifecycleEvent event, long recipient, String channel, String template) {}
}
