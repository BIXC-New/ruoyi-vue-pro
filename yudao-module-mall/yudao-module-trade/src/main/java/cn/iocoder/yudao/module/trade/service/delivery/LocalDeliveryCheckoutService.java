package cn.iocoder.yudao.module.trade.service.delivery;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.number.NumberUtils;
import cn.iocoder.yudao.framework.ip.core.Area;
import cn.iocoder.yudao.framework.ip.core.enums.AreaTypeEnum;
import cn.iocoder.yudao.framework.ip.core.utils.AreaUtils;
import cn.iocoder.yudao.module.member.api.address.dto.MemberAddressRespDTO;
import cn.iocoder.yudao.module.trade.api.delivery.LocalDeliveryStoreApi;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryPickUpStoreDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryPickUpStoreMapper;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Address;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Coordinates;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Dispatch;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Goods;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Quote;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Route;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO.OrderItem;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryProviderConfigService.ProviderOption;
import cn.iocoder.yudao.module.system.framework.paid.PaidApi;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard.Budget;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.springframework.beans.factory.annotation.Value;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_LOCAL_UNAVAILABLE;

@Service
@Slf4j
public class LocalDeliveryCheckoutService implements LocalDeliveryStoreApi {

    private final DeliveryPickUpStoreMapper storeMapper;
    private final LocalDeliveryProviderConfigService providerConfigService;
    private final Map<String, LocalDeliveryClient> clients;

    private final PaidApiGuard guard;
    private final LocalDeliveryBudgetProperties properties;
    private final boolean tenantEnabled;

    public LocalDeliveryCheckoutService(DeliveryPickUpStoreMapper storeMapper,
                                        LocalDeliveryProviderConfigService providerConfigService,
                                        List<LocalDeliveryClient> clients, PaidApiGuard guard,
                                        LocalDeliveryBudgetProperties properties,
                                        @Value("${yudao.tenant.enable:true}") boolean tenantEnabled) {
        this.guard = guard;
        this.properties = properties;
        this.tenantEnabled = tenantEnabled;
        this.storeMapper = storeMapper;
        this.providerConfigService = providerConfigService;
        this.clients = clients.stream().collect(Collectors.toUnmodifiableMap(LocalDeliveryClient::getProvider,
                Function.identity()));
    }

    @Override
    public void validateLocalDeliveryStore(Long storeId) {
        requireStore(storeId);
    }

    public void validateStoreConfig(DeliveryPickUpStoreDO store) {
        if (!Boolean.TRUE.equals(store.getLocalDeliveryEnabled())) {
            return;
        }
        Integer city = cityOf(store.getAreaId());
        if (city == null || coordinatesOf(store).isEmpty()) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "发货门店需要有效的城市、详细地址和坐标");
        }
        String scope = store.getLocalDeliveryScope();
        if ("CITY".equals(scope)) {
            return;
        }
        if ("RADIUS".equals(scope) && store.getLocalDeliveryRadius() != null && store.getLocalDeliveryRadius() > 0) {
            return;
        }
        if ("DISTRICT".equals(scope) && store.getLocalDeliveryAreaIds() != null
                && !store.getLocalDeliveryAreaIds().isEmpty()
                && store.getLocalDeliveryAreaIds().stream().allMatch(id -> isDistrictOf(id, city))) {
            return;
        }
        throw exception(DELIVERY_LOCAL_UNAVAILABLE, "请填写有效的配送范围");
    }

    public Optional<LocalDeliveryClient> findClient(String provider) {
        return provider == null ? Optional.empty() : Optional.ofNullable(clients.get(provider));
    }

    public List<ProviderOption> getProviders() {
        Map<String, ProviderOption> options = new HashMap<>();
        clients.values().forEach(client -> options.put(client.getProvider(),
                new ProviderOption(client.getProvider(), client.getProviderName(), true)));
        providerConfigService.getOptions().forEach(option -> options.put(option.code(), option));
        return options.values().stream().sorted(Comparator.comparing(ProviderOption::code)).toList();
    }

    private LocalDeliveryClient requireAvailableClient(String provider) {
        // 停用后阻止新的询价。已有配送单仍可通过已注册的适配器查单或取消。
        return findClient(provider).filter(client -> !providerConfigService.isDisabled(provider))
                .orElseThrow(() -> exception(DELIVERY_LOCAL_UNAVAILABLE, "发货门店暂未启用可用的服务商"));
    }

    // 仅用于用户主动发起的同城预判、定位和报价，不阻断已经支付订单的履约和对账。
    private void reserve(MemberAddressRespDTO address) {
        var user = SecurityFrameworkUtils.getLoginUser();
        Long tenant = tenantEnabled ? TenantContextHolder.getTenantId() : Long.valueOf(0);
        if (user == null || !UserTypeEnum.MEMBER.getValue().equals(user.getUserType())
                || user.getId() == null || user.getId() <= 0
                || tenantEnabled && (tenant == null || tenant <= 0 || TenantContextHolder.isIgnore()
                        || !tenant.equals(user.getTenantId()))
                || address != null && !user.getId().equals(address.getUserId())) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "请重新登录并选择收货地址");
        }
        try {
            String actor = tenant + ":" + user.getId();
            guard.reserve(PaidApi.Resource.LOCAL_DELIVERY,
                    new Budget("member:min:" + actor, properties.getMemberPerMinute(), 60_000),
                    new Budget("member:day:" + actor, properties.getMemberPerDay(), 86_400_000),
                    new Budget("tenant:min:" + tenant, properties.getTenantPerMinute(), 60_000),
                    new Budget("tenant:day:" + tenant, properties.getTenantPerDay(), 86_400_000),
                    new Budget("global:day", properties.getGlobalPerDay(), 86_400_000));
        } catch (RuntimeException ex) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "同城配送查询暂不可用，请稍后重试");
        }
    }

    public String preview(Long storeId, Coordinates position) {
        DeliveryPickUpStoreDO store = requireStore(storeId);
        LocalDeliveryClient client = requireAvailableClient(store.getLocalDeliveryProvider());
        Integer areaId;
        try {
            reserve(null);
            areaId = client.locateArea(position).orElse(null);
        } catch (ServiceException denied) {
            areaId = null;
        } catch (RuntimeException ex) {
            log.warn("[preview][门店({}) 定位服务异常({})]", storeId, ex.getClass().getSimpleName());
            areaId = null;
        }
        if (areaId == null) {
            return "无法确定当前位置的配送范围，请在结算时选择收货地址";
        }
        validateArea(store, areaId);
        validateDistance(store, coordinatesOf(store).orElseThrow(), position);
        return "当前位置在门店配送范围内，结算时将再次核验";
    }

    public Dispatch quote(List<OrderItem> items, MemberAddressRespDTO address) {
        if (address == null) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "请选择收货地址");
        }
        Long storeId = items.get(0).getLocalDeliveryStoreId();
        if (items.stream().anyMatch(item -> !Objects.equals(storeId, item.getLocalDeliveryStoreId()))) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "所选商品需要从不同门店发货，请分开下单");
        }
        DeliveryPickUpStoreDO store = requireStore(storeId);
        Integer receiverAreaId = address.getAreaId();
        validateArea(store, receiverAreaId);
        LocalDeliveryClient client = requireAvailableClient(store.getLocalDeliveryProvider());
        Coordinates senderCoordinates = coordinatesOf(store)
                .orElseThrow(() -> exception(DELIVERY_LOCAL_UNAVAILABLE, "发货门店坐标无效"));
        Address sender = new Address(store.getName(), store.getPhone(), store.getAreaId(),
                AreaUtils.format(store.getAreaId()), store.getDetailAddress(), senderCoordinates);
        Address receiverAddress = new Address(address.getName(), address.getMobile(), receiverAreaId,
                AreaUtils.format(receiverAreaId), address.getDetailAddress(), null);
        try {
            reserve(address);
            Coordinates receiverCoordinates = client.locate(receiverAddress).filter(Coordinates::isValid)
                    .orElseThrow(() -> exception(DELIVERY_LOCAL_UNAVAILABLE, "收货地址无法定位，请完善详细地址"));
            validateDistance(store, senderCoordinates, receiverCoordinates);
            Address receiver = new Address(receiverAddress.name(), receiverAddress.mobile(), receiverAreaId,
                    receiverAddress.areaName(), receiverAddress.detail(), receiverCoordinates);
            List<Goods> goods = items.stream()
                    .map(item -> new Goods(item.getSpuName(), item.getCount(), item.getWeight()))
                    .toList();
            Route route = new Route(sender, receiver, goods);
            reserve(address);
            Quote quote = client.quote(route).filter(value -> value.fee() >= 0)
                    .orElseThrow(() -> exception(DELIVERY_LOCAL_UNAVAILABLE, "服务商暂无法配送该地址"));
            return new Dispatch(client.getProvider(), route, quote);
        } catch (ServiceException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.warn("[quote][门店({}) 服务商({}) 询价失败({})]", storeId, client.getProvider(),
                    ex.getClass().getSimpleName());
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "服务商询价暂不可用，请重试");
        }
    }

    private DeliveryPickUpStoreDO requireStore(Long storeId) {
        DeliveryPickUpStoreDO store = storeId == null ? null : storeMapper.selectById(storeId);
        if (store == null || !CommonStatusEnum.ENABLE.getStatus().equals(store.getStatus())
                || !Boolean.TRUE.equals(store.getLocalDeliveryEnabled())) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "请选择已启用同城配送的发货门店");
        }
        validateStoreConfig(store);
        return store;
    }

    private static void validateArea(DeliveryPickUpStoreDO store, Integer receiverAreaId) {
        Integer senderCity = cityOf(store.getAreaId());
        if (!senderCity.equals(cityOf(receiverAreaId))) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "收货地址与发货门店不在同一城市");
        }
        if ("DISTRICT".equals(store.getLocalDeliveryScope())
                && !store.getLocalDeliveryAreaIds().contains(receiverAreaId.longValue())) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "收货地址不在门店配送区县内");
        }
    }

    private static void validateDistance(DeliveryPickUpStoreDO store, Coordinates sender, Coordinates receiver) {
        if (!"RADIUS".equals(store.getLocalDeliveryScope())) {
            return;
        }
        double distanceKm = NumberUtils.getDistance(sender.latitude(), sender.longitude(),
                receiver.latitude(), receiver.longitude());
        if (distanceKm * 1000 > store.getLocalDeliveryRadius()) {
            throw exception(DELIVERY_LOCAL_UNAVAILABLE, "收货地址超出门店配送距离");
        }
    }

    private static Integer cityOf(Integer areaId) {
        return areaId == null ? null : AreaUtils.getParentIdByType(areaId, AreaTypeEnum.CITY);
    }

    private static boolean isDistrictOf(Long id, Integer city) {
        if (id == null || id <= 0 || id > Integer.MAX_VALUE) {
            return false;
        }
        Area area = AreaUtils.getArea(id.intValue());
        return area != null && AreaTypeEnum.DISTRICT.getType().equals(area.getType())
                && city.equals(cityOf(area.getId()));
    }

    private static Optional<Coordinates> coordinatesOf(DeliveryPickUpStoreDO store) {
        if (store.getLatitude() == null || store.getLongitude() == null) {
            return Optional.empty();
        }
        return Optional.of(new Coordinates(store.getLatitude(), store.getLongitude())).filter(Coordinates::isValid);
    }

}
