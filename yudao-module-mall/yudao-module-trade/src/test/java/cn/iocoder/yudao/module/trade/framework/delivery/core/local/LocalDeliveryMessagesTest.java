package cn.iocoder.yudao.module.trade.framework.delivery.core.local;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_LOCAL_PRICE_CHANGED;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_LOCAL_UNAVAILABLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LocalDeliveryMessagesTest {

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void translatesOrderErrorsWithoutChangingTheErrorCode() {
        setLocale(MallLanguage.ENGLISH);

        ServiceException unavailable = LocalDeliveryMessages.localizeException(
                exception(DELIVERY_LOCAL_UNAVAILABLE, "同城配送不可用：骑手尚未确认送达"));
        assertEquals(DELIVERY_LOCAL_UNAVAILABLE.getCode(), unavailable.getCode());
        assertEquals("The courier has yet to confirm delivery.", unavailable.getMessage());

        ServiceException priceChanged = LocalDeliveryMessages.localizeException(exception(DELIVERY_LOCAL_PRICE_CHANGED));
        assertEquals(DELIVERY_LOCAL_PRICE_CHANGED.getCode(), priceChanged.getCode());
        assertEquals("The local delivery fee has changed. Review your order again.", priceChanged.getMessage());
        assertEquals("其他错误", LocalDeliveryMessages.localizeException(new ServiceException(400, "其他错误")).getMessage());
    }

    @Test
    void translatesAvailabilityAndCheckoutReasonsForEnglishApp() {
        setLocale(MallLanguage.ENGLISH);

        assertEquals("Your location is within delivery range. Availability will be checked again at checkout.",
                LocalDeliveryMessages.localize("当前位置在门店配送范围内，结算时将再次核验"));
        assertEquals("Select a shipping address.",
                LocalDeliveryMessages.localize("同城配送不可用：请选择收货地址"));
        assertEquals("Local delivery is unavailable.", LocalDeliveryMessages.localize("未知配送错误"));
        assertNull(LocalDeliveryMessages.localize(null));
    }

    @Test
    void preservesChineseMessagesForChineseApp() {
        setLocale(MallLanguage.CHINESE);

        assertEquals("同城配送不可用：请选择收货地址", LocalDeliveryMessages.localize("同城配送不可用：请选择收货地址"));
        assertEquals(DELIVERY_LOCAL_PRICE_CHANGED.getMsg(),
                LocalDeliveryMessages.localizeException(exception(DELIVERY_LOCAL_PRICE_CHANGED)).getMessage());
    }

    private void setLocale(String locale) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(MallLanguage.OVERRIDE_HEADER, locale);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

}
