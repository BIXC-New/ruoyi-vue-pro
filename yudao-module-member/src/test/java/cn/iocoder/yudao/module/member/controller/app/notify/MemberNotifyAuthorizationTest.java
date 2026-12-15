package cn.iocoder.yudao.module.member.controller.app.notify;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.controller.admin.notify.vo.message.NotifyMessageMyPageReqVO;
import cn.iocoder.yudao.module.system.dal.dataobject.notify.NotifyMessageDO;
import cn.iocoder.yudao.module.system.service.notify.NotifyMessageService;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MemberNotifyAuthorizationTest {

    @AfterEach
    void reset() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    void deniesAnonymousWrongAudienceAndCrossTenantBeforeCallingService() {
        var repository = mock(NotifyMessageService.class);
        var controller = new AppMemberNotifyMessageController(repository, true);
        assertEquals(401, assertThrows(ServiceException.class, controller::count).getCode());
        TenantContextHolder.setTenantId(8L);
        authenticate(UserTypeEnum.ADMIN, 8L);
        assertEquals(403, assertThrows(ServiceException.class, controller::count).getCode());
        authenticate(UserTypeEnum.MEMBER, 7L);
        assertEquals(403, assertThrows(ServiceException.class, () -> controller.markRead(List.of(1L))).getCode());
        verifyNoInteractions(repository);
    }

    @Test
    void allOperationsUseMemberSessionAndOnlyExposeAllowlistedReferences() {
        var repository = mock(NotifyMessageService.class);
        var controller = new AppMemberNotifyMessageController(repository, true);
        TenantContextHolder.setTenantId(7L);
        authenticate(UserTypeEnum.MEMBER, 7L);
        var request = new NotifyMessageMyPageReqVO();
        var messages = List.of(
                NotifyMessageDO.builder().id(2L).templateCode("trade_lifecycle_order_paid")
                        .templateParams(Map.of("orderId", 30, "afterSaleId", -1, "fixture", "hidden")).build(),
                NotifyMessageDO.builder().id(3L).templateCode("general_news").templateParams(Map.of("orderId", 99)).build());
        when(repository.getMyMyNotifyMessagePage(request, 42L, 1)).thenReturn(new PageResult<>(messages, 2L));
        var output = controller.page(request).getData().getList();
        assertEquals(30L, output.get(0).orderId());
        assertNull(output.get(0).afterSaleId());
        assertNull(output.get(1).orderId());
        controller.count();
        controller.markRead(List.of(2L, 3L));
        controller.markAllRead();
        verify(repository).getUnreadNotifyMessageCount(42L, 1);
        verify(repository).updateNotifyMessageRead(List.of(2L, 3L), 42L, 1);
        verify(repository).updateAllNotifyMessageRead(42L, 1);
    }

    @Test
    void realMapperMarksOnlyCurrentTenantAndMemberRows() throws Exception {
        TenantContextHolder.setTenantId(7L);
        var source = new org.apache.ibatis.datasource.unpooled.UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:" + java.util.UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=FALSE", "sa", "");
        var config = new com.baomidou.mybatisplus.core.MybatisConfiguration(new org.apache.ibatis.mapping.Environment(
                "fixture", new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(), source));
        config.setLocalCacheScope(org.apache.ibatis.session.LocalCacheScope.STATEMENT);
        var plugin = new com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor();
        plugin.addInnerInterceptor(new com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor(
                new cn.iocoder.yudao.framework.tenant.core.db.TenantDatabaseInterceptor(
                        new cn.iocoder.yudao.framework.tenant.config.TenantProperties())));
        config.addInterceptor(plugin);
        config.addMapper(cn.iocoder.yudao.module.system.dal.mysql.notify.NotifyMessageMapper.class);
        try (var session = new com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder().build(config).openSession();
             var sql = session.getConnection().createStatement()) {
            sql.execute("""
                CREATE TABLE system_notify_message(id BIGINT PRIMARY KEY,user_id BIGINT,user_type INT,
                    tenant_id BIGINT,read_status BOOLEAN,read_time TIMESTAMP,deleted BOOLEAN);
                INSERT INTO system_notify_message VALUES
                    (1,42,1,7,FALSE,NULL,FALSE),(2,42,2,7,FALSE,NULL,FALSE),
                    (3,42,1,8,FALSE,NULL,FALSE),(4,43,1,7,FALSE,NULL,FALSE),
                    (5,42,1,7,FALSE,NULL,TRUE);
                ALTER TABLE system_notify_message ADD update_time TIMESTAMP;
                ALTER TABLE system_notify_message ADD updater VARCHAR(64);
                """);
            var mapper = session.getMapper(cn.iocoder.yudao.module.system.dal.mysql.notify.NotifyMessageMapper.class);
            assertEquals(1L, mapper.selectUnreadCountByUserIdAndUserType(42L, 1));
            assertEquals(1, mapper.updateListRead(List.of(1L, 2L, 3L, 4L, 5L), 42L, 1));
            assertEquals(0L, mapper.selectUnreadCountByUserIdAndUserType(42L, 1));
            assertEquals(1L, mapper.selectUnreadCountByUserIdAndUserType(42L, 2));
            assertEquals(1L, mapper.selectUnreadCountByUserIdAndUserType(43L, 1));
            TenantContextHolder.setTenantId(8L);
            assertEquals(1L, mapper.selectUnreadCountByUserIdAndUserType(42L, 1));
        }
    }

    private static void authenticate(UserTypeEnum type, long tenant) {
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(42L).setTenantId(tenant).setUserType(type.getValue()),
                new MockHttpServletRequest());
    }
}
