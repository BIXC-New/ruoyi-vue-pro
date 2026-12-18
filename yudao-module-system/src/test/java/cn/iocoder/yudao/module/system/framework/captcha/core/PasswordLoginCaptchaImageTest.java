package cn.iocoder.yudao.module.system.framework.captcha.core;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.framework.captcha.config.YudaoCaptchaConfiguration;
import com.anji.captcha.model.vo.CaptchaVO;
import com.anji.captcha.service.CaptchaService;
import com.anji.captcha.properties.AjCaptchaProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import java.util.Map;
import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PasswordLoginCaptchaImageTest {
    @SuppressWarnings("unchecked")
    @Test
    void actualProviderProducesImagesAndScopedGateAcceptsItsPayload() throws Exception {
        try (var context = new AnnotationConfigApplicationContext()) {
            var redis = mock(StringRedisTemplate.class);
            var values = mock(ValueOperations.class);
            when(redis.opsForValue()).thenReturn(values);
            context.registerBean(StringRedisTemplate.class, () -> redis);
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("synthetic",
                    Map.of("aj.captcha.cache-type", "redis", "aj.captcha.type", "blockPuzzle",
                            "aj.captcha.jigsaw", "classpath:images/jigsaw", "aj.captcha.pic-click", "classpath:images/pic-click",
                            "aj.captcha.interference-options", "0", "aj.captcha.water-mark", "fixture")));
            context.register(YudaoCaptchaConfiguration.class);
            context.refresh();

            var request = new CaptchaVO();
            request.setCaptchaType("blockPuzzle");
            var provider = context.getBean(CaptchaService.class);
            assertEquals("0", context.getBean(AjCaptchaProperties.class).getInterferenceOptions());
            TenantContextHolder.setTenantId(7L);
            try {
                var gate = new PasswordLoginCaptcha(provider, redis, true, new org.springframework.mock.env.MockEnvironment());
                var mapper = new ObjectMapper();
                for (var audience : PasswordLoginCaptcha.Audience.values()) {
                    for (int index = 0; index < 32; index++) {
                        var result = gate.get(audience, request, new MockHttpServletRequest());
                        assertEquals("0000", result.getRepCode(), audience + " sample " + index);
                        var body = mapper.valueToTree(result).path("repData");
                        assertFalse(body.path("token").asText().isBlank());
                        for (String field : new String[]{"originalImageBase64", "jigsawImageBase64"}) {
                            var bytes = Base64.getDecoder().decode(body.path(field).asText());
                            assertTrue(bytes.length > 0, field);
                            var image = ImageIO.read(new ByteArrayInputStream(bytes));
                            assertNotNull(image, field);
                            assertEquals(155, image.getHeight(), field);
                        }
                    }
                    verify(values, times(32)).set(startsWith("password-login-captcha:v1:" + audience.name() + ":7:p:"),
                            eq("blockPuzzle"), eq(java.time.Duration.ofMinutes(2)));
                }
            } finally {
                TenantContextHolder.clear();
            }
        }
    }
}
