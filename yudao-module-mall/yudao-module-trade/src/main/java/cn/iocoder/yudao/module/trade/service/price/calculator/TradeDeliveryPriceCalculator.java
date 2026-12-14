package cn.iocoder.yudao.module.trade.service.price.calculator;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.collection.CollectionUtils;
import cn.iocoder.yudao.module.member.api.address.MemberAddressApi;
import cn.iocoder.yudao.module.member.api.address.dto.MemberAddressRespDTO;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryPickUpStoreDO;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryExpressChargeModeEnum;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Dispatch;
import cn.iocoder.yudao.module.trade.service.config.TradeConfigService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressTemplateService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryPickUpStoreService;
import cn.iocoder.yudao.module.trade.service.delivery.LocalDeliveryCheckoutService;
import cn.iocoder.yudao.module.trade.service.delivery.bo.DeliveryExpressTemplateRespBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateReqBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO.OrderItem;
import jakarta.annotation.Resource;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.*;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;

/**
 * 运费的 {@link TradePriceCalculator} 实现类
 *
 * @author jason
 */
@Component
@Order(TradePriceCalculator.ORDER_DELIVERY)
public class TradeDeliveryPriceCalculator implements TradePriceCalculator {

    @Resource
    private MemberAddressApi addressApi;

    @Resource
    private DeliveryPickUpStoreService deliveryPickUpStoreService;
    @Resource
    private DeliveryExpressTemplateService deliveryExpressTemplateService;
    @Resource
    private TradeConfigService tradeConfigService;
    @Resource
    private LocalDeliveryCheckoutService localDeliveryCheckoutService;

    @Override
    public void calculate(TradePriceCalculateReqBO param, TradePriceCalculateRespBO result) {
        if (param.getDeliveryType() == null) {
            return;
        }
        if (DeliveryTypeEnum.LOCAL.getType().equals(param.getDeliveryType())) {
            calculateLocal(param, result);
            return;
        }
        // 校验是不是存在商品不能门店自提，或者不能快递发货的情况。就是说，配送方式不匹配哈
        if (CollectionUtils.anyMatch(result.getItems(), item ->
                (!DeliveryTypeEnum.EXPRESS.getType().equals(param.getDeliveryType()) || Boolean.TRUE.equals(item.getSelected()))
                        && !CollUtil.contains(item.getDeliveryTypes(), param.getDeliveryType()))) {
            throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TYPE_ILLEGAL);
        }

        if (DeliveryTypeEnum.PICK_UP.getType().equals(param.getDeliveryType())) {
            calculateByPickUp(param);
        } else if (DeliveryTypeEnum.EXPRESS.getType().equals(param.getDeliveryType())) {
            calculateExpress(param, result);
        }
    }

    private void calculateLocal(TradePriceCalculateReqBO param, TradePriceCalculateRespBO result) {
        List<OrderItem> items = filterList(result.getItems(), OrderItem::getSelected);
        if (items.isEmpty() || items.stream().anyMatch(item ->
                !CollUtil.contains(item.getDeliveryTypes(), DeliveryTypeEnum.LOCAL.getType()))) {
            result.setLocalDeliveryUnavailableReason("订单中有商品不支持同城配送");
            return;
        }
        MemberAddressRespDTO address = param.getAddressId() == null ? null
                : addressApi.getAddress(param.getAddressId(), param.getUserId());
        Dispatch dispatch;
        try {
            dispatch = localDeliveryCheckoutService.quote(items, address);
        } catch (ServiceException ex) {
            if (!DELIVERY_LOCAL_UNAVAILABLE.getCode().equals(ex.getCode())) {
                throw ex;
            }
            result.setLocalDeliveryUnavailableReason(ex.getMessage());
            return;
        }

        // 按件数分摊配送费，尾项吸收分摊余数，供按商品退款使用。
        int totalCount = items.stream().mapToInt(OrderItem::getCount).sum();
        int totalFee = dispatch.quote().fee();
        int remainingFee = totalFee;
        for (int i = 0; i < items.size(); i++) {
            OrderItem item = items.get(i);
            int fee = i == items.size() - 1 ? remainingFee : (int) ((long) totalFee * item.getCount() / totalCount);
            remainingFee -= fee;
            item.setDeliveryPrice(fee);
            TradePriceCalculatorHelper.recountPayPrice(item);
        }
        result.setLocalDeliveryDispatch(dispatch);
        TradePriceCalculatorHelper.recountAllPrice(result);
    }

    private void calculateByPickUp(TradePriceCalculateReqBO param) {
        if (param.getPickUpStoreId() == null) {
            // 价格计算时，如果为空就不算~最终下单，会校验该字段不允许空
            return;
        }
        DeliveryPickUpStoreDO pickUpStore = deliveryPickUpStoreService.getDeliveryPickUpStore(param.getPickUpStoreId());
        if (pickUpStore == null || CommonStatusEnum.DISABLE.getStatus().equals(pickUpStore.getStatus())) {
            throw exception(PICK_UP_STORE_NOT_EXISTS);
        }
    }

    // ========= 快递发货 ==========

    private void calculateExpress(TradePriceCalculateReqBO param, TradePriceCalculateRespBO result) {
        // 0. 得到收件地址区域
        if (param.getAddressId() == null) {
            // 价格计算时，如果为空就不算~最终下单，会校验该字段不允许空
            return;
        }
        MemberAddressRespDTO address = addressApi.getAddress(param.getAddressId(), param.getUserId());
        List<OrderItem> selected = filterList(result.getItems(), OrderItem::getSelected);
        if (address == null || address.getAreaId() == null || selected.isEmpty()
                || selected.stream().anyMatch(item -> item.getDeliveryTemplateId() == null)) {
            throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TEMPLATE_NOT_FOUND);
        }
        Map<Long, List<OrderItem>> groups = convertMultiMap(selected, OrderItem::getDeliveryTemplateId);
        Map<Long, DeliveryExpressTemplateRespBO> templates = deliveryExpressTemplateService
                .getExpressTemplateMapByIdsAndArea(groups.keySet(), address.getAreaId());

        // 包邮只减免费用，不扩大配送范围。先校验全部分组，再分摊，避免混合订单漏算。
        for (Map.Entry<Long, List<OrderItem>> group : groups.entrySet()) {
            validateCoverage(group.getValue(), templates == null ? null : templates.get(group.getKey()));
        }
        if (Boolean.TRUE.equals(result.getFreeDelivery()) || isGlobalExpressFree(result)) {
            return;
        }
        groups.forEach((id, items) -> {
            DeliveryExpressTemplateRespBO template = templates.get(id);
            if (!isExpressTemplateFree(items, template.getChargeMode(), template.getFree())) {
                calculateExpressFeeByChargeMode(items, template.getChargeMode(), template.getCharge());
            }
        });
        TradePriceCalculatorHelper.recountAllPrice(result);
    }

    private void validateCoverage(List<OrderItem> items, DeliveryExpressTemplateRespBO template) {
        if (template == null || DeliveryExpressChargeModeEnum.valueOf(template.getChargeMode()) == null) {
            throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TEMPLATE_NOT_FOUND);
        }
        DeliveryExpressTemplateRespBO.Free free = template.getFree();
        if (free != null && (free.getFreeCount() == null || free.getFreeCount() < 0
                || free.getFreePrice() == null || free.getFreePrice() < 0)) {
            throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TEMPLATE_NOT_FOUND);
        }
        DeliveryExpressTemplateRespBO.Charge charge = template.getCharge();
        if (charge == null) {
            // 仅配置包邮的地区，必须同时满足件数和金额门槛。
            if (!isExpressTemplateFree(items, template.getChargeMode(), free)) {
                throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TEMPLATE_NOT_FOUND);
            }
            return;
        }
        // 存量数据同样校验，避免零续件量、负费用等错误进入计价。
        if (charge.getStartCount() == null || !Double.isFinite(charge.getStartCount()) || charge.getStartCount() < 0
                || charge.getExtraCount() == null || !Double.isFinite(charge.getExtraCount()) || charge.getExtraCount() <= 0
                || charge.getStartPrice() == null || charge.getStartPrice() < 0
                || charge.getExtraPrice() == null || charge.getExtraPrice() < 0) {
            throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TEMPLATE_NOT_FOUND);
        }
    }

    /**
     * 是否全局包邮
     *
     * @param result 计算结果
     * @return 是否包邮
     */
    private boolean isGlobalExpressFree(TradePriceCalculateRespBO result) {
        TradeConfigDO config = tradeConfigService.getTradeConfig();
        // 情况一：交易中心配置不存在默认不包邮
        if (config == null) {
            return false;
        }
        // 情况二：开启了全局包邮 && 满足包邮金额
        return Boolean.TRUE.equals(config.getDeliveryExpressFreeEnabled()) &&
                result.getPrice().getPayPrice() >= config.getDeliveryExpressFreePrice();
    }

    /**
     * 按配送方式来计算运费
     *
     * @param orderItems     SKU 商品项目
     * @param chargeMode     配送计费方式
     * @param templateCharge 快递运费配置
     */
    private void calculateExpressFeeByChargeMode(List<OrderItem> orderItems, Integer chargeMode,
                                                 DeliveryExpressTemplateRespBO.Charge templateCharge) {
        double totalChargeValue = getTotalChargeValue(orderItems, chargeMode);
        int deliveryPrice = templateCharge.getStartPrice();
        if (totalChargeValue > templateCharge.getStartCount() && templateCharge.getExtraPrice() > 0) {
            double extraNum = Math.ceil((totalChargeValue - templateCharge.getStartCount()) / templateCharge.getExtraCount());
            if (extraNum > (Integer.MAX_VALUE - deliveryPrice) / templateCharge.getExtraPrice()) {
                throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TEMPLATE_NOT_FOUND);
            }
            deliveryPrice += templateCharge.getExtraPrice() * (int) extraNum;
        }

        // 2. 分摊快递费用到 SKU. 退费的时候，可能按照 SKU 考虑退费金额
        int remainPrice = deliveryPrice;
        for (int i = 0; i < orderItems.size(); i++) {
            TradePriceCalculateRespBO.OrderItem item = orderItems.get(i);
            int partPrice;
            double chargeValue = getChargeValue(item, chargeMode);
            if (i < orderItems.size() - 1) { // 减一的原因，是因为拆分时，如果按照比例，可能会出现.所以最后一个，使用反减
                partPrice = (int) (deliveryPrice * (chargeValue / totalChargeValue));
                remainPrice -= partPrice;
            } else {
                partPrice = remainPrice;
            }
            Assert.isTrue(partPrice >= 0, "分摊金额必须大于等于 0");
            // 更新快递运费
            item.setDeliveryPrice(partPrice);
            TradePriceCalculatorHelper.recountPayPrice(item);
        }
    }

    /**
     * 检查是否包邮
     *
     * @param chargeMode   配送计费方式
     * @param templateFree 包邮配置
     */
    private boolean isExpressTemplateFree(List<OrderItem> orderItems, Integer chargeMode,
                                          DeliveryExpressTemplateRespBO.Free templateFree) {
        if (templateFree == null) {
            return false;
        }
        double totalChargeValue = getTotalChargeValue(orderItems, chargeMode);
        double totalPrice = TradePriceCalculatorHelper.calculateTotalPayPrice(orderItems);
        return totalChargeValue >= templateFree.getFreeCount() && totalPrice >= templateFree.getFreePrice();
    }

    private double getTotalChargeValue(List<OrderItem> orderItems, Integer chargeMode) {
        double total = 0;
        for (OrderItem orderItem : orderItems) {
            total += getChargeValue(orderItem, chargeMode);
        }
        return total;
    }

    private double getChargeValue(OrderItem orderItem, Integer chargeMode) {
        DeliveryExpressChargeModeEnum chargeModeEnum = DeliveryExpressChargeModeEnum.valueOf(chargeMode);
        switch (chargeModeEnum) {
            case COUNT:
                return orderItem.getCount();
            case WEIGHT:
                return orderItem.getWeight() != null ? orderItem.getWeight() * orderItem.getCount() : 0;
            case VOLUME:
                return orderItem.getVolume() != null ? orderItem.getVolume() * orderItem.getCount() : 0;
            default:
                throw new IllegalArgumentException(StrUtil.format("未知的计费模式({})", chargeMode));
        }
    }

}
