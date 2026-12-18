package cn.iocoder.yudao.module.pay.service.notify;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/** For deployment-approved destinations only. JDK certificate/hostname verification; redirects never inherit the tenant header. */
final class PayBusinessNotifyTransport {
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private static final int MAX_RESPONSE = 16 * 1024;
    private PayBusinessNotifyTransport() {}

    static CommonResult<?> post(String destination, Map<String,String> headers, String json) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(destination)).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json));
        headers.forEach(builder::header);
        try {
            var response = CLIENT.send(builder.build(), info -> new BoundedBody());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException();
            }
            var data = JsonUtils.getObjectMapper().readTree(response.body());
            if (data == null || !data.path("code").isIntegralNumber() || !data.get("code").canConvertToInt()) {
                throw new IllegalStateException();
            }
            int code = data.get("code").intValue();
            return CommonResult.isSuccess(code) ? CommonResult.success(true) : CommonResult.error(code, "业务未确认通知");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("支付业务通知中断");
        } catch (Exception e) {
            // Do not retain the untrusted response or the URL in application diagnostics.
            throw new IllegalStateException("支付业务通知未取得有效应答");
        }
    }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private int remaining = MAX_RESPONSE;
        @Override
        public CompletionStage<byte[]> getBody() {
            return delegate.getBody();
        }
        @Override
        public void onSubscribe(Flow.Subscription s) {
            subscription = s;
            delegate.onSubscribe(s);
        }
        @Override
        public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > remaining) {
                    subscription.cancel();
                    delegate.onError(new IllegalStateException("响应过大"));
                    return;
                }
                remaining -= buffer.remaining();
            }
            delegate.onNext(buffers);
        }
        @Override
        public void onError(Throwable error) {
            delegate.onError(error);
        }
        @Override
        public void onComplete() {
            delegate.onComplete();
        }
    }
}
