package cn.iocoder.yudao.module.pay.service.transfer;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.controller.app.transfer.AppPayTransferController;
import cn.iocoder.yudao.module.pay.dal.dataobject.transfer.PayTransferDO;
import cn.iocoder.yudao.module.pay.dal.mysql.transfer.PayTransferMapper;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MemberTransferRefreshTest {
    @AfterEach
    void cleanup() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }
    @Test
    void controllerPassesOnlyAuthenticatedMemberAndMatchingTenant() {
        var service = mock(PayTransferService.class);
        var controller = new AppPayTransferController();
        ReflectionTestUtils.setField(controller, "transferService", service);
        ReflectionTestUtils.setField(controller, "tenantEnabled", true);
        var member = new LoginUser().setId(7L).setUserType(UserTypeEnum.MEMBER.getValue()).setTenantId(4L);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(member, null, List.of()));
        TenantContextHolder.setTenantId(4L);
        assertTrue(controller.syncTransfer(12L).getData());
        verify(service).syncMemberTransfer(12L,4L,7L);
        TenantContextHolder.setTenantId(8L);
        assertThrows(RuntimeException.class, () -> controller.syncTransfer(12L));
        verifyNoMoreInteractions(service);
    }

    @Test
    void onlyOwnedPendingTransfersCanRequestReconciliationAndDuplicateChecksAreCoalesced() {
        var service = new PayTransferServiceImpl();
        var mapper = mock(PayTransferMapper.class);
        var channels = mock(PayChannelService.class);
        var redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        ReflectionTestUtils.setField(service,"transferMapper",mapper);
        ReflectionTestUtils.setField(service,"channelService",channels);
        ReflectionTestUtils.setField(service,"stringRedisTemplate",redis);
        assertThrows(RuntimeException.class, () -> service.syncMemberTransfer(12L,4L,7L));
        var order = new PayTransferDO().setId(12L).setChannelId(6L).setStatus(10);
        when(mapper.selectOwnedMemberTransfer(12L,4L,7L)).thenReturn(order);
        service.syncMemberTransfer(12L,4L,7L);
        verifyNoInteractions(channels, redis);
        order.setStatus(5);
        when(redis.opsForValue().setIfAbsent("pay:transfer:member-sync:4:12","1",Duration.ofSeconds(15)))
                .thenReturn(true, false);
        service.syncMemberTransfer(12L,4L,7L);
        service.syncMemberTransfer(12L,4L,7L);
        verify(channels,times(1)).getPayClient(6L);
    }
}
