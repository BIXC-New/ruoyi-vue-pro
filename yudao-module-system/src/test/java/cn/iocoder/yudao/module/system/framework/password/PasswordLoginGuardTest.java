package cn.iocoder.yudao.module.system.framework.password;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;

import static cn.iocoder.yudao.framework.common.enums.UserTypeEnum.ADMIN;
import static cn.iocoder.yudao.module.system.enums.ErrorCodeConstants.AUTH_LOGIN_BAD_CREDENTIALS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PasswordLoginGuardTest {

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
    }

    @Test
    void missingOrIgnoredTenantAndUnavailableRedisNeverPass() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        var guard = new PasswordLoginGuard(redis, new PasswordLoginLockProperties(), true, mock(PasswordEncoder.class));
        assertThrows(ServiceException.class, () -> guard.begin(ADMIN, 1L, "fixture", AUTH_LOGIN_BAD_CREDENTIALS));
        TenantContextHolder.setTenantId(1L);
        TenantContextHolder.setIgnore(true);
        assertThrows(ServiceException.class, () -> guard.begin(ADMIN, 1L, "fixture", AUTH_LOGIN_BAD_CREDENTIALS));
        verifyNoInteractions(redis);
        TenantContextHolder.setIgnore(false);
        doReturn(null).when(redis).execute(any(RedisScript.class), anyList(), any(Object[].class));
        assertThrows(ServiceException.class, () -> guard.begin(ADMIN, 1L, "fixture", AUTH_LOGIN_BAD_CREDENTIALS));
        doThrow(new IllegalStateException()).when(redis).execute(any(RedisScript.class), anyList(), any(Object[].class));
        assertThrows(ServiceException.class, () -> guard.succeed("test", AUTH_LOGIN_BAD_CREDENTIALS));
    }

    @Test
    void invalidConfigurationFailsAtStartup() {
        var properties = new PasswordLoginLockProperties();
        properties.setResetAfter(Duration.ofHours(1));
        assertThrows(IllegalArgumentException.class, properties::validate);
        properties.setResetAfter(Duration.ofHours(24));
        properties.setRepeatThreshold(0);
        assertThrows(IllegalArgumentException.class, properties::validate);
    }
}
