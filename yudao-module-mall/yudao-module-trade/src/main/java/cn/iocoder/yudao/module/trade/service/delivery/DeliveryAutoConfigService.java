package cn.iocoder.yudao.module.trade.service.delivery;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto.DeliveryAutoConfigReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto.DeliveryAutoConfigRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryAutoConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryAutoConfigMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryAutoLogMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressMapper;
import cn.iocoder.yudao.module.trade.framework.delivery.config.TradeExpressProperties;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.ExpressClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.impl.kd100.Kd100ExpressClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.DeliveryShipmentClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.shipment.Kd100DeliveryShipmentClient;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import jakarta.annotation.Resource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import cn.iocoder.yudao.module.trade.framework.delivery.config.ExpressClientConfig;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_AUTO_CONFIG_INVALID;

@Service
public class DeliveryAutoConfigService {

    @Resource
    private DeliveryAutoConfigMapper deliveryAutoConfigMapper;
    @Resource
    private DeliveryAutoLogMapper logMapper;
    @Resource
    private DeliveryExpressMapper expressMapper;
    @Resource
    private AdminUserApi adminUserApi;
    private final org.springframework.web.client.RestTemplate trackHttp = ExpressClientConfig.trackingRestTemplate();

    @Resource
    private List<DeliveryShipmentClient> shipmentClients;

    public DeliveryAutoConfigDO getCurrent() {
        return deliveryAutoConfigMapper.selectPreferred(providerCodes(), false);
    }

    public DeliveryAutoConfigDO getCurrentForUpdate() {
        return deliveryAutoConfigMapper.selectPreferred(providerCodes(), true);
    }

    public DeliveryAutoConfigDO getByProvider(String provider) {
        return deliveryAutoConfigMapper.selectCurrent(provider, false);
    }

    public List<DeliveryAutoConfigDO> getByProviders(Collection<String> providers) {
        return deliveryAutoConfigMapper.selectByProviders(providers);
    }

    public List<ProviderOption> getProviders() {
        return shipmentClients.stream()
                .map(client -> new ProviderOption(client.getProvider(), client.getProviderName()))
                .sorted(Comparator.comparing(ProviderOption::code))
                .toList();
    }

    private List<String> providerCodes() {
        return shipmentClients.stream().map(DeliveryShipmentClient::getProvider).toList();
    }

    public PageResult<DeliveryAutoConfigRespVO> getConfigPage(PageParam page) {
        PageResult<DeliveryAutoConfigDO> configs = deliveryAutoConfigMapper.selectPage(page);
        return new PageResult<>(configs.getList().stream().map(this::toResponse).toList(), configs.getTotal());
    }

    public DeliveryAutoConfigRespVO getConfig(Long id) {
        DeliveryAutoConfigDO config = deliveryAutoConfigMapper.selectById(id);
        if (config == null) {
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "自动寄件配置不存在");
        }
        return toResponse(config);
    }

    private DeliveryAutoConfigRespVO toResponse(DeliveryAutoConfigDO config) {
        return new DeliveryAutoConfigRespVO(config.getId(), config.getProvider(), config.getEnabled(),
                config.getPriority(), config.getSenderName(),
                config.getSenderMobile(), config.getSenderAddress(), config.getCallbackUrl(),
                config.getNotifyUserId(), config.getFallbackWeight(), config.getExpressIds(),
                StrUtil.isNotBlank(config.getApiKey()), StrUtil.isNotBlank(config.getApiSecret()),
                StrUtil.isNotBlank(config.getCustomer()));
    }

    @Transactional(rollbackFor = Exception.class)
    public Long saveConfig(Long id, DeliveryAutoConfigReqVO req) {
        String provider = req.getProvider();
        if (!providerCodes().contains(provider)) {
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "该寄件平台尚未接入");
        }
        DeliveryAutoConfigDO config = deliveryAutoConfigMapper.selectCurrent(provider, id != null);
        if (id == null && config != null) {
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "该寄件平台已配置，请编辑已有记录");
        }
        if (id != null && (config == null || !id.equals(config.getId()))) {
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "配置不存在或寄件平台已变更");
        }
        validateCredentialLength(req.getApiKey(), req.getApiSecret(), req.getCustomer());
        String callbackUrl = req.getCallbackUrl().trim();
        validateCallbackUrl(callbackUrl);
        List<Long> expressIds = req.getExpressIds().stream().distinct().toList();
        List<DeliveryExpressDO> companies = expressMapper.selectListByStatus(
                CommonStatusEnum.ENABLE.getStatus());
        if (Boolean.TRUE.equals(req.getEnabled()) && companies.stream().filter(company -> expressIds.contains(company.getId()))
                .filter(company -> company.getCode().matches("[A-Za-z0-9_-]{1,32}"))
                .count() != expressIds.size()) {
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "候选快递必须启用并填写有效的平台快递编码");
        }
        if (Boolean.TRUE.equals(req.getEnabled())) {
            adminUserApi.validateUser(req.getNotifyUserId());
        }
        DeliveryAutoConfigDO update = new DeliveryAutoConfigDO().setProvider(provider)
                .setEnabled(req.getEnabled()).setPriority(req.getPriority()).setSenderName(req.getSenderName().trim())
                .setSenderMobile(req.getSenderMobile().trim()).setSenderAddress(req.getSenderAddress().trim())
                .setCallbackUrl(callbackUrl).setNotifyUserId(req.getNotifyUserId())
                .setFallbackWeight(req.getFallbackWeight()).setExpressIds(expressIds)
                .setApiKey(StrUtil.trimToNull(req.getApiKey())).setApiSecret(StrUtil.trimToNull(req.getApiSecret()))
                .setCustomer(StrUtil.trimToNull(req.getCustomer()));
        if (Boolean.TRUE.equals(update.getEnabled())
                && (StrUtil.isAllBlank(update.getApiKey(), config == null ? null : config.getApiKey())
                || StrUtil.isAllBlank(update.getApiSecret(), config == null ? null : config.getApiSecret())
                || StrUtil.isAllBlank(update.getCustomer(), config == null ? null : config.getCustomer()))) {
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "启用前请配置 Key、Secret 和查询 Customer");
        }
        if (config != null && (StrUtil.isNotBlank(update.getApiKey()) || StrUtil.isNotBlank(update.getApiSecret()))
                && logMapper.hasActiveShipment(provider)) {
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "存在待处理的寄件任务，请先核对任务再更换下单密钥");
        }
        if (config == null) {
            try {
                deliveryAutoConfigMapper.insert(update);
            } catch (DuplicateKeyException ex) {
                throw exception(DELIVERY_AUTO_CONFIG_INVALID, "该寄件平台已配置，请编辑已有记录");
            }
        } else {
            deliveryAutoConfigMapper.updateById(update.setId(config.getId()));
        }
        return update.getId();
    }

    public record ProviderOption(String code, String name) {
    }

    public ExpressClient getTrackClient(String provider) {
        if (!Kd100DeliveryShipmentClient.PROVIDER.equals(provider)) {
            return null;
        }
        DeliveryAutoConfigDO config = getByProvider(provider);
        if (config == null || StrUtil.hasBlank(config.getApiKey(), config.getCustomer())) {
            return null;
        }
        TradeExpressProperties.Kd100Config credentials = new TradeExpressProperties.Kd100Config();
        credentials.setKey(config.getApiKey());
        credentials.setCustomer(config.getCustomer());
        return new Kd100ExpressClient(trackHttp, credentials);
    }

    private void validateCredentialLength(String... credentials) {
        for (String credential : credentials) {
            if (credential != null && credential.length() > 255) {
                throw exception(DELIVERY_AUTO_CONFIG_INVALID, "平台凭据长度不能超过 255 个字符");
            }
        }
    }

    private void validateCallbackUrl(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException ex) {
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "请填写可公开访问的 HTTPS 回调地址");
        }
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !uri.getPath().endsWith("/trade/delivery/auto/callback")
                || url.getBytes(StandardCharsets.UTF_8).length > 150) {
            throw exception(DELIVERY_AUTO_CONFIG_INVALID, "回调地址须以 /trade/delivery/auto/callback 结尾");
        }
    }

}
