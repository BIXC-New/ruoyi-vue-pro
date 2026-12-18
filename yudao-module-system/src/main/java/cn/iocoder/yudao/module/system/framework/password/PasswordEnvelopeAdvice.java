package cn.iocoder.yudao.module.system.framework.password;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;

/** 仅替换 MVC 消息转换器的输入；不把解密后的请求体写回 Servlet 或访问日志缓存。 */
@ControllerAdvice
public class PasswordEnvelopeAdvice extends RequestBodyAdviceAdapter {
    private static final int MAX_BYTES = 32 * 1024;
    private final PasswordEnvelope envelope;

    public PasswordEnvelopeAdvice(PasswordEnvelope envelope) {
        this.envelope = envelope;
    }

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        PasswordBody annotation = parameter.getMethodAnnotation(PasswordBody.class);
        return annotation != null && envelope.required(annotation.value());
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage input, MethodParameter parameter, Type targetType,
                                           Class<? extends HttpMessageConverter<?>> converterType) throws IOException {
        PasswordOperation op = parameter.getMethodAnnotation(PasswordBody.class).value();
        MediaType type = input.getHeaders().getContentType();
        if (type == null || !MediaType.APPLICATION_JSON.isCompatibleWith(type)) {
            throw PasswordEnvelope.reject(op, PasswordEnvelope.Failure.INVALID_ENVELOPE);
        }
        byte[] raw = input.getBody().readNBytes(MAX_BYTES + 1);
        if (raw.length > MAX_BYTES) {
            throw PasswordEnvelope.reject(op, PasswordEnvelope.Failure.INVALID_ENVELOPE);
        }
        byte[] clear = envelope.open(op, raw);
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(input.getHeaders());
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setContentLength(clear.length);
        return new HttpInputMessage() {
            @Override
            public InputStream getBody() {
                return new ByteArrayInputStream(clear);
            }
            @Override
            public HttpHeaders getHeaders() {
                return headers;
            }
        };
    }
}
