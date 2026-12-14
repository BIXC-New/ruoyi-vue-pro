package cn.iocoder.yudao.module.system.framework.password;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.web.core.util.CredentialRequests;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.EncryptionMethod;
import com.nimbusds.jose.JWEAlgorithm;
import com.nimbusds.jose.JWEObject;
import com.nimbusds.jose.crypto.RSADecrypter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static cn.iocoder.yudao.module.system.enums.ErrorCodeConstants.AUTH_PASSWORD_ENVELOPE_INVALID;

/** 短时、单次、有用途的口令信封。密钥由运行环境注入，Redis 中只有不可逆索引和标记。 */
@Slf4j
@Service
public class PasswordEnvelope {
    enum Failure {
        CHALLENGE_CONTEXT, CHALLENGE_RATE_LIMIT, REDIS_UNAVAILABLE, INVALID_ENVELOPE,
        WRONG_KID, DECRYPT_FAILED, INVALID_CONTEXT, EXPIRED_USED_OR_CONTEXT_MISMATCH
    }

    public record Request(@NotBlank @Size(max = 100) String path, @NotNull @Size(max = 128) String account) {}
    public record Challenge(boolean required, String nonce, String kid, String publicKey) {}

    static final Duration TTL = Duration.ofSeconds(60);
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();
    private static final Pattern NONCE = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern COMPACT = Pattern.compile("[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+){4}");
    private static final Set<String> HEADERS = Set.of("alg", "enc", "kid");
    private static final DefaultRedisScript<Long> RATE = new DefaultRedisScript<>(
            "local n=redis.call('incr',KEYS[1]); if n==1 then redis.call('expire',KEYS[1],60) end; return n", Long.class);

    private final StringRedisTemplate redis;
    private final boolean adminRequired;
    private final boolean memberRequired;
    private final boolean tenantEnabled;
    private final RSAPrivateCrtKey privateKey;
    private final String publicKey;
    private final String kid;

    public PasswordEnvelope(StringRedisTemplate redis,
                            @Value("${yudao.password-envelope.admin-required:${PASSWORD_ENVELOPE_ADMIN_REQUIRED:false}}") boolean adminRequired,
                            @Value("${yudao.password-envelope.member-required:${PASSWORD_ENVELOPE_MEMBER_REQUIRED:false}}") boolean memberRequired,
                            @Value("${yudao.tenant.enable:true}") boolean tenantEnabled,
                            @Value("${yudao.password-envelope.private-key:${PASSWORD_ENVELOPE_PRIVATE_KEY:}}") String pkcs8) {
        this.redis = redis;
        this.adminRequired = adminRequired;
        this.memberRequired = memberRequired;
        this.tenantEnabled = tenantEnabled;
        if (!adminRequired && !memberRequired) {
            privateKey = null;
            publicKey = null;
            kid = null;
            return;
        }
        try {
            KeyFactory rsa = KeyFactory.getInstance("RSA");
            privateKey = (RSAPrivateCrtKey) rsa.generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pkcs8.strip())));
            if (privateKey.getModulus().bitLength() < 2048) {
                throw new IllegalArgumentException();
            }
            byte[] spki = rsa.generatePublic(new RSAPublicKeySpec(privateKey.getModulus(),
                    privateKey.getPublicExponent())).getEncoded();
            publicKey = Base64.getEncoder().encodeToString(spki);
            kid = URL.encodeToString(MessageDigest.getInstance("SHA-256").digest(spki));
        } catch (Exception ignored) {
            // 不透传底层密钥解析异常或配置值。强制模式不得因配置缺失回退。
            throw new IllegalStateException("Password envelope requires a valid RSA PKCS#8 key (at least 2048 bits)");
        }
    }

    public Challenge issue(boolean admin, Request request, String peer) {
        PasswordOperation op = PasswordOperation.resolve(admin, request.path());
        if (!required(op)) {
            return new Challenge(false, null, null, null);
        }
        Failure failure = Failure.CHALLENGE_CONTEXT;
        try {
            String context = context(op, request.account());
            failure = Failure.REDIS_UNAVAILABLE;
            // 只使用容器已解析的对端地址；不要自行信任转发头。
            Long count = redis.execute(RATE, List.of("auth:password:rate:" + digest(peer)));
            if (count == null || count > 120) {
                if (count != null) {
                    failure = Failure.CHALLENGE_RATE_LIMIT;
                }
                throw invalid();
            }
            byte[] random = new byte[32];
            RANDOM.nextBytes(random);
            String nonce = URL.encodeToString(random);
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key(context, nonce), "1", TTL))) {
                throw invalid();
            }
            return new Challenge(true, nonce, kid, publicKey);
        } catch (Exception ignored) {
            throw reject(op, failure);
        }
    }

    boolean required(PasswordOperation op) {
        return op.admin ? adminRequired : memberRequired;
    }

    byte[] open(PasswordOperation op, byte[] input) {
        Failure failure = Failure.INVALID_ENVELOPE;
        try {
            JsonNode outer = JSON.readTree(input);
            if (!outer.isObject() || outer.size() != 1 || !outer.path("sealedPassword").isTextual()) {
                throw invalid();
            }
            String compact = outer.get("sealedPassword").textValue();
            if (!COMPACT.matcher(compact).matches()) {
                throw invalid();
            }
            // 在 JOSE 解析、解密前拒绝重复键、压缩、远端密钥和任何扩展头。
            JsonNode header = JSON.readTree(Base64.getUrlDecoder().decode(compact.substring(0, compact.indexOf('.'))));
            if (!header.isObject() || header.size() != HEADERS.size() || !HEADERS.stream().allMatch(header::has)
                    || !JWEAlgorithm.RSA_OAEP_256.getName().equals(header.get("alg").textValue())
                    || !EncryptionMethod.A256GCM.getName().equals(header.get("enc").textValue())) {
                throw invalid();
            }
            if (!kid.equals(header.get("kid").textValue())) {
                failure = Failure.WRONG_KID;
                throw invalid();
            }
            JWEObject jwe = JWEObject.parse(compact);
            failure = Failure.DECRYPT_FAILED;
            jwe.decrypt(new RSADecrypter(privateKey));
            failure = Failure.INVALID_ENVELOPE;
            JsonNode payload = JSON.readTree(jwe.getPayload().toBytes());
            JsonNode body = payload.path("body");
            String nonce = payload.path("nonce").textValue();
            if (payload.size() != 2 || !body.isObject() || nonce == null || !NONCE.matcher(nonce).matches()) {
                throw invalid();
            }
            String account = op.accountField == null ? "" : body.path(op.accountField).textValue();
            // 绑定摘要是唯一 Redis 键。DEL 本身原子，跨实例并发只有首次能删除成功。
            failure = Failure.INVALID_CONTEXT;
            String index = key(context(op, account), nonce);
            failure = Failure.REDIS_UNAVAILABLE;
            if (!Boolean.TRUE.equals(redis.delete(index))) {
                failure = Failure.EXPIRED_USED_OR_CONTEXT_MISMATCH;
                throw invalid();
            }
            failure = Failure.INVALID_ENVELOPE;
            return JSON.writeValueAsBytes(body);
        } catch (Exception ignored) {
            throw reject(op, failure);
        }
    }

    private String context(PasswordOperation op, String account) {
        Long tenant = TenantContextHolder.getTenantId();
        if (tenantEnabled && tenant == null) {
            throw invalid();
        }
        if (op.accountField == null) {
            Long actor = SecurityFrameworkUtils.getLoginUserId();
            if (actor == null || !"".equals(account)) {
                throw invalid();
            }
            account = actor.toString();
        } else if (account == null || account.isBlank() || account.length() > 128) {
            throw invalid();
        }
        return kid + ":" + tenant + ":" + op.method + ":" + op.path + ":" + account;
    }

    private static String key(String context, String nonce) throws Exception {
        return "auth:password:once:" + digest(context + ":" + nonce);
    }

    private static String digest(String text) throws Exception {
        return URL.encodeToString(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    static ServiceException reject(PasswordOperation operation, Failure failure) {
        // 定长枚举 + 服务端 trace；不得记录输入、密文、账号、异常或来路不明的 header。
        log.warn("[password-envelope] traceId={} operation={} result={}",
                CredentialRequests.traceId(ServletUtils.getRequest()), operation.name(), failure.name());
        return invalid();
    }

    static ServiceException invalid() {
        return new ServiceException(AUTH_PASSWORD_ENVELOPE_INVALID);
    }
}
