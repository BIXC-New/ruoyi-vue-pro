package cn.iocoder.yudao.module.trade.service.payment;

import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Objects;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

@Service
public class MallAppPaymentService {
    public static final ErrorCode UNAVAILABLE = new ErrorCode(1_011_000_099, "当前商城应用没有可用的支付渠道");
    @jakarta.annotation.Resource
    private cn.iocoder.yudao.module.pay.service.order.MallWechatPayment wechat;
    @jakarta.annotation.Resource
    private cn.iocoder.yudao.module.pay.service.channel.PayChannelService payChannels;

    private boolean allowed(long storefront, long channelId, String code) {
        if ("wallet".equals(code)) return true;
        if (storefront <= 0 || !"wx_lite".equals(code)) return false;
        var channel = payChannels.getChannel(channelId);
        return channel != null && wechat.available(storefront, channelId, channel.getConfig());
    }
    private final JdbcTemplate jdbc;
    private final TradeOrderProperties properties;

    public MallAppPaymentService(JdbcTemplate jdbc, TradeOrderProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    public record Route(long appId, long payAppId, long channelId, String appKey,
                        String orderNotifyUrl, String refundNotifyUrl) {}
    public record Binding(Long appId, Long payAppId, List<String> channelCodes) {}
    public record Option(long id, String name, List<String> channelCodes) {}
    public record Channels(List<String> channelCodes) {}

    private long tenant() {
        Long id = TenantContextHolder.getTenantId();
        if (id == null || TenantContextHolder.isIgnore()) throw exception(UNAVAILABLE);
        return id;
    }

    private void checkApp(long id) {
        if (jdbc.queryForList("SELECT id FROM promotion_mall_app WHERE tenant_id=? AND id=?", Long.class,
                tenant(), id).size() != 1) throw exception(UNAVAILABLE);
    }

    public Binding get(long id) {
        checkApp(id);
        var bindings = jdbc.query("""
                SELECT b.pay_app_id, c.code FROM trade_mall_app_pay_binding b
                LEFT JOIN pay_channel c ON c.id=b.channel_id AND c.app_id=b.pay_app_id AND c.tenant_id=b.tenant_id
                WHERE b.tenant_id=? AND b.mall_app_id=?
                """, (r,n) -> new Binding(id, r.getLong(1), r.getString(2)==null ? List.of() : List.of(r.getString(2))), tenant(), id);
        return bindings.isEmpty() ? new Binding(id, null, List.of()) : bindings.get(0);
    }

    private static final String ELIGIBLE = """
            FROM pay_app p JOIN pay_channel c ON c.app_id=p.id AND c.tenant_id=p.tenant_id
                 AND c.code IN ('wallet','wx_lite') AND c.status=0 AND c.deleted=0
            JOIN pay_app legacy ON legacy.tenant_id=p.tenant_id AND legacy.app_key=?
                 AND legacy.deleted=0
            WHERE p.tenant_id=? AND p.status=0 AND p.deleted=0
                 AND (SELECT COUNT(*) FROM pay_app d WHERE d.tenant_id=legacy.tenant_id
                      AND d.app_key=legacy.app_key AND d.deleted=0)=1
                 AND p.order_notify_url <> '' AND p.refund_notify_url <> ''
              AND (SELECT COUNT(*) FROM pay_channel one WHERE one.tenant_id=p.tenant_id AND one.app_id=p.id
                   AND one.code=c.code AND one.status=0 AND one.deleted=0)=1
            """;

    private record Candidate(Option option, Route route, boolean callbacksMatch) {}

    private List<Candidate> candidates(long storefrontId) {
        return jdbc.query("""
                SELECT p.id,p.name,p.app_key,p.order_notify_url,p.refund_notify_url,c.id AS channel_id,c.code,
                       legacy.order_notify_url AS expected_order,legacy.refund_notify_url AS expected_refund
                """ + ELIGIBLE + " ORDER BY p.id", (r,n) -> {
            String order = r.getString("expected_order"), refund = r.getString("expected_refund");
            return new Candidate(new Option(r.getLong("id"), r.getString("name"), List.of(r.getString("code"))),
                    new Route(storefrontId,r.getLong("id"),r.getLong("channel_id"),r.getString("app_key"),order,refund),
                    Objects.equals(order,r.getString("order_notify_url"))
                            && Objects.equals(refund,r.getString("refund_notify_url")));
        }, properties.getPayAppKey(),tenant()).stream()
                .filter(c -> c.callbacksMatch() && allowed(storefrontId,c.route().channelId(),c.option().channelCodes().get(0)))
                .toList();
    }

    public List<Option> options() {
        return options(null);
    }

    public List<Option> options(Long appId) {
        if (appId != null) checkApp(appId);
        var options = new java.util.LinkedHashMap<Long,Option>();
        for (Candidate c : candidates(appId == null ? 0 : appId)) {
            options.merge(c.option().id(),c.option(),(a,b) -> new Option(a.id(),a.name(),
                    java.util.stream.Stream.concat(a.channelCodes().stream(),b.channelCodes().stream()).sorted().toList()));
        }
        return List.copyOf(options.values());
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Binding binding) {
        if (binding == null || binding.appId() == null || binding.channelCodes() == null) throw exception(UNAVAILABLE);
        checkApp(binding.appId());
        long tenant = tenant();
        if (binding.payAppId() == null && binding.channelCodes().isEmpty()) {
            jdbc.update("DELETE FROM trade_mall_app_pay_binding WHERE tenant_id=? AND mall_app_id=?",tenant,binding.appId());
            return;
        }
        if (binding.payAppId() == null || binding.channelCodes().size()!=1) throw exception(UNAVAILABLE);
        var routes = candidates(binding.appId()).stream().filter(c -> c.option().channelCodes().equals(binding.channelCodes()))
                .map(Candidate::route).filter(route -> route.payAppId() == binding.payAppId()).toList();
        if (routes.size() != 1) throw exception(UNAVAILABLE);
        var route = routes.get(0);
        jdbc.update("""
                INSERT INTO trade_mall_app_pay_binding(tenant_id,mall_app_id,pay_app_id,channel_id) VALUES(?,?,?,?)
                ON DUPLICATE KEY UPDATE pay_app_id=VALUES(pay_app_id),channel_id=VALUES(channel_id)
                """, tenant,binding.appId(),route.payAppId(),route.channelId());
    }

    public Route require(long appId) {
        var route = selected(appId);
        // A terminal hint is a UX guard only; the provider still verifies the actual mini program code.
        if (route.option().channelCodes().contains("wx_lite")
                && !cn.iocoder.yudao.framework.common.enums.TerminalEnum.WECHAT_MINI_PROGRAM.getTerminal()
                    .equals(cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils.getTerminal())) {
            throw exception(UNAVAILABLE);
        }
        return route.route();
    }

    private Candidate selected(long appId) {
        var binding = jdbc.query("""
                SELECT b.pay_app_id,b.channel_id FROM trade_mall_app_pay_binding b
                JOIN promotion_mall_app a ON a.tenant_id=b.tenant_id AND a.id=b.mall_app_id AND a.enabled=TRUE
                WHERE b.tenant_id=? AND b.mall_app_id=?
                """, (r,n) -> new long[]{r.getLong(1),r.getLong(2)},tenant(),appId);
        if (binding.size() != 1) throw exception(UNAVAILABLE);
        var candidates = candidates(appId).stream().filter(c -> c.route().payAppId()==binding.get(0)[0]
                && c.route().channelId()==binding.get(0)[1]).toList();
        if (candidates.size() != 1) throw exception(UNAVAILABLE);
        return candidates.get(0);
    }

    public Channels channels(Long payOrderId, Long memberId) {
        Long appId = MallPaymentAppContext.current();
        if (appId == null) return new Channels(List.of());
        if (payOrderId == null) {
            try { return new Channels(selected(appId).option().channelCodes()); }
            catch (cn.iocoder.yudao.framework.common.exception.ServiceException ex) {
                if (!Objects.equals(ex.getCode(), UNAVAILABLE.getCode())) throw ex;
                return new Channels(List.of());
            }
        }
        var channels = jdbc.query("""
                SELECT c.code,c.id FROM pay_order o
                JOIN pay_channel c ON c.tenant_id=o.tenant_id AND c.app_id=o.app_id AND c.id=o.mall_channel_id
                     AND c.status=0 AND c.deleted=0 AND c.code IN ('wallet','wx_lite')
                JOIN pay_app p ON p.id=o.app_id AND p.tenant_id=o.tenant_id AND p.status=0 AND p.deleted=0
                JOIN trade_order t ON t.pay_order_id=o.id AND t.tenant_id=o.tenant_id
                     AND t.deleted=0 AND t.user_id=o.user_id
                     AND o.merchant_order_id=CONCAT('', t.id)
                WHERE o.id=? AND o.tenant_id=? AND o.mall_app_id=? AND o.user_id=? AND o.user_type=1
                     AND o.status=0 AND o.deleted=0 AND t.status=0
                """,(r,n) -> java.util.Map.entry(r.getString(1),r.getLong(2)),payOrderId,tenant(),appId,memberId);
        if (channels.size()!=1) return new Channels(List.of());
        var channel = channels.get(0);
        return new Channels(allowed(appId, channel.getValue(), channel.getKey()) ? List.of(channel.getKey()) : List.of());
    }
}
