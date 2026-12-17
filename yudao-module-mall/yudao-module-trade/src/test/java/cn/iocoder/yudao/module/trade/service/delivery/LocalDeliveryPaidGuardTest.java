package cn.iocoder.yudao.module.trade.service.delivery;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.api.address.dto.MemberAddressRespDTO;
import cn.iocoder.yudao.module.system.framework.paid.PaidApi;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard;
import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard.Budget;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryPickUpStoreDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryPickUpStoreMapper;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Coordinates;
import cn.iocoder.yudao.module.trade.framework.delivery.core.local.LocalDeliveryClient.Quote;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO.OrderItem;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LocalDeliveryPaidGuardTest {
    private final PaidApiGuard guard = mock(PaidApiGuard.class);
    private final LocalDeliveryClient client = mock(LocalDeliveryClient.class);
    private final Coordinates point = new Coordinates(36.65, 117.12);
    private final List<OrderItem> items = List.of(new OrderItem().setLocalDeliveryStoreId(5L).setCount(1));
    private final MemberAddressRespDTO address = new MemberAddressRespDTO().setUserId(42L).setAreaId(370102);
    private LocalDeliveryCheckoutService checkout;

    @BeforeEach
    void init() {
        TenantContextHolder.setTenantId(1L);
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(42L).setUserType(UserTypeEnum.MEMBER.getValue())
                .setTenantId(1L), new MockHttpServletRequest());
        var mapper = mock(DeliveryPickUpStoreMapper.class);
        when(mapper.selectById(5L)).thenReturn(new DeliveryPickUpStoreDO().setId(5L)
                .setStatus(CommonStatusEnum.ENABLE.getStatus()).setLocalDeliveryEnabled(true)
                .setAreaId(370102).setLatitude(point.latitude()).setLongitude(point.longitude())
                .setLocalDeliveryScope("CITY").setLocalDeliveryProvider("demo"));
        when(client.getProvider()).thenReturn("demo");
        when(client.locateArea(point)).thenReturn(Optional.of(370102));
        when(client.locate(any())).thenReturn(Optional.of(point));
        when(client.quote(any())).thenReturn(Optional.of(new Quote(250, null, "test")));
        checkout = new LocalDeliveryCheckoutService(mapper, mock(LocalDeliveryProviderConfigService.class),
                List.of(client), guard, new LocalDeliveryBudgetProperties(), true);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    void everyOutboundOperationReservesSharedBudget() {
        assertTrue(checkout.preview(5L, point).contains("再次核验"));
        assertEquals(250, checkout.quote(items, address).quote().fee());
        verify(guard, times(3)).reserve(PaidApi.Resource.LOCAL_DELIVERY,
                new Budget("member:min:1:42", 24, 60_000), new Budget("member:day:1:42", 180, 86_400_000),
                new Budget("tenant:min:1", 180, 60_000), new Budget("tenant:day:1", 2000, 86_400_000),
                new Budget("global:day", 10000, 86_400_000));
    }

    @Test
    void rejectsUnownedAddressMismatchedTenantAndAnonymousBeforeBilling() {
        assertThrows(ServiceException.class, () -> checkout.quote(items, address.setUserId(10L)));
        TenantContextHolder.setTenantId(2L);
        assertThrows(ServiceException.class, () -> checkout.quote(items, address.setUserId(42L)));
        SecurityContextHolder.clearContext();
        assertTrue(checkout.preview(5L, point).contains("无法确定"));
        verifyNoInteractions(guard);
        verify(client, never()).locateArea(any());
        verify(client, never()).locate(any());
    }

    @Test
    void failedReservationDoesNotProvideFreeDelivery() {
        doThrow(new IllegalStateException()).doNothing().doThrow(new IllegalStateException())
                .when(guard).reserve(eq(PaidApi.Resource.LOCAL_DELIVERY), any(Budget[].class));
        assertTrue(checkout.preview(5L, point).contains("无法确定"));
        assertThrows(ServiceException.class, () -> checkout.quote(items, address));
        verify(client, never()).locateArea(any());
        verify(client).locate(any());
        verify(client, never()).quote(any());
    }
}
