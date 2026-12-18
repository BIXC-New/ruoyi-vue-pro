package cn.iocoder.yudao.module.trade.service.payment;

import cn.iocoder.yudao.framework.common.enums.TerminalEnum;
import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.web.core.util.MallPaymentAppContext;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import cn.iocoder.yudao.module.pay.service.order.MallWechatPayment;
import cn.iocoder.yudao.module.trade.dal.mysql.payment.MallAppPaymentMapper;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

@Service
public class MallAppPaymentService {
    public static final ErrorCode UNAVAILABLE = new ErrorCode(1_011_000_099, "当前商城应用没有可用的支付渠道");
    @Resource
    private MallWechatPayment wechat;
    @Resource
    private PayChannelService payChannels;

    private final MallAppPaymentMapper paymentMapper;
    private final TradeOrderProperties properties;

    public MallAppPaymentService(MallAppPaymentMapper paymentMapper, TradeOrderProperties properties) {
        this.paymentMapper = paymentMapper;
        this.properties = properties;
    }

    public record Route(long appId, long payAppId, long channelId, String appKey,
                        String orderNotifyUrl, String refundNotifyUrl) {}
    public record Binding(Long appId, Long payAppId, List<String> channelCodes) {}
    public record Option(long id, String name, List<String> channelCodes) {}
    public record Channels(List<String> channelCodes) {}

    private boolean allowed(long storefront, long channelId, String code) {
        if ("wallet".equals(code)) {
            return true;
        }
        if (storefront <= 0 || !"wx_lite".equals(code)) {
            return false;
        }
        var channel = payChannels.getChannel(channelId);
        return channel != null && wechat.available(storefront, channelId, channel.getConfig());
    }

    private long tenant() {
        Long id = TenantContextHolder.getTenantId();
        if (id == null || TenantContextHolder.isIgnore()) {
            throw exception(UNAVAILABLE);
        }
        return id;
    }

    private void checkApp(long id) {
        if (paymentMapper.selectMallAppIds(tenant(), id).size() != 1) {
            throw exception(UNAVAILABLE);
        }
    }

    public Binding get(long id) {
        checkApp(id);
        var bindings = paymentMapper.selectBinding(tenant(), id);
        if (bindings.isEmpty()) {
            return new Binding(id, null, List.of());
        }
        var binding = bindings.get(0);
        var channels = binding.channelCode() == null ? List.<String>of() : List.of(binding.channelCode());
        return new Binding(id, binding.payAppId(), channels);
    }

    private record Candidate(Option option, Route route, boolean callbacksMatch) {}

    private List<Candidate> candidates(long storefrontId) {
        return paymentMapper.selectCandidates(tenant(), properties.getPayAppKey()).stream()
                .map(row -> new Candidate(new Option(row.appId(), row.name(), List.of(row.code())),
                        new Route(storefrontId, row.appId(), row.channelId(), row.appKey(),
                                row.expectedOrderUrl(), row.expectedRefundUrl()),
                        Objects.equals(row.expectedOrderUrl(), row.orderUrl())
                                && Objects.equals(row.expectedRefundUrl(), row.refundUrl())))
                .filter(c -> c.callbacksMatch()
                        && allowed(storefrontId, c.route().channelId(), c.option().channelCodes().get(0)))
                .toList();
    }

    public List<Option> options() {
        return options(null);
    }

    public List<Option> options(Long appId) {
        if (appId != null) {
            checkApp(appId);
        }
        var options = new LinkedHashMap<Long, Option>();
        for (Candidate c : candidates(appId == null ? 0 : appId)) {
            options.merge(c.option().id(), c.option(), (first, next) -> new Option(first.id(), first.name(),
                    Stream.concat(first.channelCodes().stream(), next.channelCodes().stream()).sorted().toList()));
        }
        return List.copyOf(options.values());
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Binding binding) {
        if (binding == null || binding.appId() == null || binding.channelCodes() == null) {
            throw exception(UNAVAILABLE);
        }
        checkApp(binding.appId());
        long tenant = tenant();
        if (binding.payAppId() == null && binding.channelCodes().isEmpty()) {
            paymentMapper.deleteBinding(tenant, binding.appId());
            return;
        }
        if (binding.payAppId() == null || binding.channelCodes().size() != 1) {
            throw exception(UNAVAILABLE);
        }
        var routes = candidates(binding.appId()).stream()
                .filter(c -> c.option().channelCodes().equals(binding.channelCodes()))
                .map(Candidate::route)
                .filter(route -> route.payAppId() == binding.payAppId())
                .toList();
        if (routes.size() != 1) {
            throw exception(UNAVAILABLE);
        }
        var route = routes.get(0);
        paymentMapper.upsertBinding(tenant, binding.appId(), route.payAppId(), route.channelId());
    }

    public Route require(long appId) {
        var route = selected(appId);
        // 终端类型只决定展示；微信侧仍需验证真实的小程序登录码。
        if (route.option().channelCodes().contains("wx_lite")
                && !TerminalEnum.WECHAT_MINI_PROGRAM.getTerminal()
                    .equals(WebFrameworkUtils.getTerminal())) {
            throw exception(UNAVAILABLE);
        }
        return route.route();
    }

    private Candidate selected(long appId) {
        var binding = paymentMapper.selectEnabledBinding(tenant(), appId);
        if (binding.size() != 1) {
            throw exception(UNAVAILABLE);
        }
        var selected = binding.get(0);
        var candidates = candidates(appId).stream()
                .filter(c -> c.route().payAppId() == selected.appId() && c.route().channelId() == selected.channelId())
                .toList();
        if (candidates.size() != 1) {
            throw exception(UNAVAILABLE);
        }
        return candidates.get(0);
    }

    public Channels channels(Long payOrderId, Long memberId) {
        Long appId = MallPaymentAppContext.current();
        if (appId == null) {
            return new Channels(List.of());
        }
        if (payOrderId == null) {
            try {
                return new Channels(selected(appId).option().channelCodes());
            } catch (ServiceException ex) {
                if (!Objects.equals(ex.getCode(), UNAVAILABLE.getCode())) {
                    throw ex;
                }
                return new Channels(List.of());
            }
        }
        var channels = paymentMapper.selectCheckoutChannels(tenant(), payOrderId, appId, memberId);
        if (channels.size() != 1) {
            return new Channels(List.of());
        }
        var channel = channels.get(0);
        return new Channels(allowed(appId, channel.id(), channel.code()) ? List.of(channel.code()) : List.of());
    }
}
