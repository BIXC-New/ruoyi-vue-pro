package cn.iocoder.yudao.module.system.framework.captcha.core;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.framework.captcha.config.YudaoCaptchaConfiguration;
import com.anji.captcha.model.common.ResponseModel;
import com.anji.captcha.model.vo.CaptchaVO;
import com.anji.captcha.properties.AjCaptchaProperties;
import com.anji.captcha.service.CaptchaService;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static cn.iocoder.yudao.module.system.framework.captcha.core.PasswordLoginCaptcha.Audience.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PasswordLoginCaptchaTest {
    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void puzzleAndTicketAreSingleUseWithTenantAndAudienceBinding() {
        TenantContextHolder.setTenantId(3L);
        var provider = mock(CaptchaService.class);
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        var entries = new HashMap<String, String>();
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(call -> {
            assertEquals(Duration.ofMinutes(2), call.getArgument(2));
            entries.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(values).set(anyString(), anyString(), any(Duration.class));
        when(values.getAndDelete(anyString())).thenAnswer(call -> entries.remove(call.getArgument(0)));
        var gate = new PasswordLoginCaptcha(provider, redis, true);
        var request = new MockHttpServletRequest();
        var input = new CaptchaVO();
        input.setCaptchaType("blockPuzzle");
        input.setToken("synthetic-puzzle");
        input.setPointJson("synthetic-solved");
        when(provider.get(any(CaptchaVO.class))).thenReturn(ResponseModel.successData(input));
        when(provider.check(any(CaptchaVO.class))).thenReturn(ResponseModel.success());
        assertTrue(gate.get(ADMIN, input, request).isSuccess());
        assertFalse(gate.check(MEMBER, input, request).isSuccess());
        TenantContextHolder.setTenantId(4L);
        assertFalse(gate.check(ADMIN, input, request).isSuccess());
        TenantContextHolder.setTenantId(3L);
        var verdict = gate.check(ADMIN, input, request);
        assertTrue(verdict.isSuccess());
        assertFalse(gate.check(ADMIN, input, request).isSuccess());
        String ticket = (String) ((Map<?, ?>) verdict.getRepData()).get("captchaVerification");
        assertThrows(ServiceException.class, () -> gate.require(MEMBER, ticket));
        TenantContextHolder.setTenantId(4L);
        assertThrows(ServiceException.class, () -> gate.require(ADMIN, ticket));
        TenantContextHolder.setTenantId(3L);
        assertDoesNotThrow(() -> gate.require(ADMIN, ticket));
        assertThrows(ServiceException.class, () -> gate.require(ADMIN, ticket));
        assertThrows(ServiceException.class, () -> gate.require(ADMIN, null));
        verify(provider, times(1)).check(any(CaptchaVO.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void explicitSingleTenantUsesDedicatedNamespaceAndMultiTenantRefusesMissingContext() {
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        var provider = mock(CaptchaService.class);
        var single = new PasswordLoginCaptcha(provider, redis, false);
        var multi = new PasswordLoginCaptcha(provider, redis, true);
        var ticket = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        when(values.getAndDelete("password-login-captcha:v1:MEMBER:single:t:" + ticket)).thenReturn("1");
        assertThrows(ServiceException.class, () -> multi.require(MEMBER, ticket));
        assertDoesNotThrow(() -> single.require(MEMBER, ticket));
        TenantContextHolder.setTenantId(1L);
        assertThrows(ServiceException.class, () -> multi.require(MEMBER, ticket));
    }

    @Test
    void vendorInterferenceIsModerateAndExplicitHigherChoiceRemains() {
        var processor = YudaoCaptchaConfiguration.passwordPuzzleInterference();
        var properties = new AjCaptchaProperties();
        properties.setInterferenceOptions("0");
        processor.postProcessAfterInitialization(properties, "captcha");
        assertEquals("1", properties.getInterferenceOptions());
        properties.setInterferenceOptions("2");
        processor.postProcessAfterInitialization(properties, "captcha");
        assertEquals("2", properties.getInterferenceOptions());
    }
}
