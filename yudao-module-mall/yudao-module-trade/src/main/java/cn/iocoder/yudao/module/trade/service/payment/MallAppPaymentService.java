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
    private static final List<String> WALLET = List.of("wallet");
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
        List<Long> apps = jdbc.queryForList("SELECT pay_app_id FROM trade_mall_app_pay_binding WHERE tenant_id=? AND mall_app_id=?",
                Long.class, tenant(), id);
        return new Binding(id, apps.isEmpty() ? null : apps.get(0), apps.isEmpty() ? List.of() : WALLET);
    }

    private static final String ELIGIBLE = """
            FROM pay_app p JOIN pay_channel c ON c.app_id=p.id AND c.tenant_id=p.tenant_id
                 AND c.code='wallet' AND c.status=0 AND c.deleted=0
            JOIN pay_app legacy ON legacy.tenant_id=p.tenant_id AND legacy.app_key=?
                 AND legacy.deleted=0
            WHERE p.tenant_id=? AND p.status=0 AND p.deleted=0
                 AND (SELECT COUNT(*) FROM pay_app d WHERE d.tenant_id=legacy.tenant_id
                      AND d.app_key=legacy.app_key AND d.deleted=0)=1
                 AND p.order_notify_url <> '' AND p.refund_notify_url <> ''
              AND (SELECT COUNT(*) FROM pay_channel one WHERE one.tenant_id=p.tenant_id AND one.app_id=p.id
                   AND one.code='wallet' AND one.status=0 AND one.deleted=0)=1
            """;

    private record Candidate(Option option, Route route, boolean callbacksMatch) {}

    private List<Candidate> candidates(long storefrontId) {
        return jdbc.query("""
                SELECT p.id,p.name,p.app_key,p.order_notify_url,p.refund_notify_url,c.id AS channel_id,
                       legacy.order_notify_url AS expected_order,legacy.refund_notify_url AS expected_refund
                """ + ELIGIBLE + " ORDER BY p.id", (r,n) -> {
            String order = r.getString("expected_order"), refund = r.getString("expected_refund");
            return new Candidate(new Option(r.getLong("id"), r.getString("name"), WALLET),
                    new Route(storefrontId,r.getLong("id"),r.getLong("channel_id"),r.getString("app_key"),order,refund),
                    Objects.equals(order,r.getString("order_notify_url"))
                            && Objects.equals(refund,r.getString("refund_notify_url")));
        }, properties.getPayAppKey(),tenant());
    }

    public List<Option> options() {
        return candidates(0).stream().filter(Candidate::callbacksMatch).map(Candidate::option).toList();
    }

    private List<Route> routes(long appId, long payAppId) {
        return candidates(appId).stream().filter(Candidate::callbacksMatch).map(Candidate::route)
                .filter(route -> route.payAppId() == payAppId).toList();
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
        if (binding.payAppId() == null || !WALLET.equals(binding.channelCodes())) throw exception(UNAVAILABLE);
        var routes = routes(binding.appId(),binding.payAppId());
        if (routes.size() != 1) throw exception(UNAVAILABLE);
        var route = routes.get(0);
        jdbc.update("""
                INSERT INTO trade_mall_app_pay_binding(tenant_id,mall_app_id,pay_app_id,channel_id) VALUES(?,?,?,?)
                ON DUPLICATE KEY UPDATE pay_app_id=VALUES(pay_app_id),channel_id=VALUES(channel_id)
                """, tenant,binding.appId(),route.payAppId(),route.channelId());
    }

    public Route require(long appId) {
        var binding = jdbc.query("""
                SELECT b.pay_app_id,b.channel_id FROM trade_mall_app_pay_binding b
                JOIN promotion_mall_app a ON a.tenant_id=b.tenant_id AND a.id=b.mall_app_id AND a.enabled=TRUE
                WHERE b.tenant_id=? AND b.mall_app_id=?
                """, (r,n) -> new long[]{r.getLong(1),r.getLong(2)},tenant(),appId);
        if (binding.size() != 1) throw exception(UNAVAILABLE);
        var candidates = routes(appId,binding.get(0)[0]);
        if (candidates.size() != 1 || candidates.get(0).channelId() != binding.get(0)[1]) throw exception(UNAVAILABLE);
        return candidates.get(0);
    }

    public Channels channels(Long payOrderId, Long memberId) {
        Long appId = MallPaymentAppContext.current();
        if (appId == null) return new Channels(List.of());
        if (payOrderId == null) {
            try { require(appId); return new Channels(WALLET); }
            catch (cn.iocoder.yudao.framework.common.exception.ServiceException ex) {
                if (!Objects.equals(ex.getCode(), UNAVAILABLE.getCode())) throw ex;
                return new Channels(List.of());
            }
        }
        var channels = jdbc.queryForList("""
                SELECT c.code FROM pay_order o
                JOIN pay_channel c ON c.tenant_id=o.tenant_id AND c.app_id=o.app_id AND c.id=o.mall_channel_id
                     AND c.status=0 AND c.deleted=0 AND c.code='wallet'
                JOIN pay_app p ON p.id=o.app_id AND p.tenant_id=o.tenant_id AND p.status=0 AND p.deleted=0
                JOIN trade_order t ON t.pay_order_id=o.id AND t.tenant_id=o.tenant_id
                     AND t.deleted=0 AND t.user_id=o.user_id
                     AND o.merchant_order_id=CONCAT('', t.id)
                WHERE o.id=? AND o.tenant_id=? AND o.mall_app_id=? AND o.user_id=? AND o.user_type=1
                     AND o.status=0 AND o.deleted=0 AND t.status=0
                """,String.class,payOrderId,tenant(),appId,memberId);
        return new Channels(channels.size()==1 ? channels : List.of());
    }
}
