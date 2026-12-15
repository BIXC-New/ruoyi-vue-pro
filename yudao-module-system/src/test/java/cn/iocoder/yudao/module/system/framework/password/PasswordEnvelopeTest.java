package cn.iocoder.yudao.module.system.framework.password;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.controller.admin.auth.AdminPasswordChallengeController;
import cn.iocoder.yudao.module.system.controller.admin.auth.AuthController;
import cn.iocoder.yudao.module.system.controller.admin.user.UserProfileController;
import cn.iocoder.yudao.module.system.service.auth.AdminAuthService;
import cn.iocoder.yudao.framework.web.core.util.CredentialRequests;
import com.fasterxml.jackson.databind.ObjectMapper;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSAEncrypter;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static cn.iocoder.yudao.module.system.framework.password.PasswordOperation.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PasswordEnvelopeTest {
    static final ObjectMapper JSON = new ObjectMapper();
    static KeyPair pair;
    static String key;
    StringRedisTemplate redis;
    final Set<String> indexes = ConcurrentHashMap.newKeySet();
    PasswordEnvelope envelope;

    @BeforeAll
    static void keys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        pair = generator.generateKeyPair();
        key = Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        TenantContextHolder.setTenantId(7L);
        redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(redis.execute(any(RedisScript.class), anyList())).thenReturn(1L);
        when(ops.setIfAbsent(anyString(), eq("1"), eq(PasswordEnvelope.TTL)))
                .thenAnswer(inv -> indexes.add(inv.getArgument(0)));
        when(redis.delete(anyString())).thenAnswer(inv -> indexes.remove((String) inv.getArgument(0)));
        envelope = new PasswordEnvelope(redis, true, true, true, key);
    }

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    static void actor(long id) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new LoginUser().setId(id), null, List.of()));
    }

    PasswordEnvelope.Challenge issue(PasswordOperation op, String account) {
        return envelope.issue(op.admin, new PasswordEnvelope.Request(op.path, account), "127.0.0.1");
    }

    static byte[] seal(PasswordEnvelope.Challenge challenge, Object body) throws Exception {
        var header = new JWEHeader.Builder(JWEAlgorithm.RSA_OAEP_256, EncryptionMethod.A256GCM)
                .keyID(challenge.kid()).build();
        var jwe = new JWEObject(header, new Payload(JSON.writeValueAsBytes(
                Map.of("nonce", challenge.nonce(), "body", body))));
        jwe.encrypt(new RSAEncrypter((RSAPublicKey) pair.getPublic()));
        return JSON.writeValueAsBytes(Map.of("sealedPassword", jwe.serialize()));
    }

    @Test
    void roundTripEveryPurposeAndNoReplays() throws Exception {
        actor(88);
        for (PasswordOperation op : values()) {
            String account = op.accountField == null ? "" : "fixture";
            var body = op.accountField == null ? Map.of("newPassword", "synthetic")
                    : Map.of(op.accountField, account, "password", "synthetic");
            var challenge = issue(op, account);
            assertEquals(Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()), challenge.publicKey());
            byte[] raw = seal(challenge, body);
            assertEquals(JSON.valueToTree(body), JSON.readTree(envelope.open(op, raw)));
            assertThrows(ServiceException.class, () -> envelope.open(op, raw));
        }
    }

    @Test
    void mixedInvalidWrongKeyAndExpiredNeverReachPlainBody() throws Exception {
        var challenge = issue(ADMIN_LOGIN, "fixture");
        var body = Map.of("username", "fixture", "password", "test-only");
        byte[] raw = seal(challenge, body);
        String token = JSON.readTree(raw).get("sealedPassword").textValue();
        for (byte[] attempt : List.of(JSON.writeValueAsBytes(body),
                JSON.writeValueAsBytes(Map.of("sealedPassword", token, "password", "test-only")),
                seal(new PasswordEnvelope.Challenge(true, challenge.nonce(), "untrusted", challenge.publicKey()), body),
                JSON.writeValueAsBytes(Map.of("sealedPassword", token.substring(0, token.lastIndexOf('.') + 1) + "AA")),
                "{\"sealedPassword\":\"x\",\"sealedPassword\":\"y\"}".getBytes())) {
            assertThrows(ServiceException.class, () -> envelope.open(ADMIN_LOGIN, attempt));
        }
        indexes.clear(); // 模拟 60 秒 TTL 到期
        assertThrows(ServiceException.class, () -> envelope.open(ADMIN_LOGIN, raw));
    }

    @Test
    void challengeCannotCrossRoutesAccountsTenantsOrUsers() throws Exception {
        var challenge = issue(ADMIN_LOGIN, "fixture");
        byte[] raw = seal(challenge, Map.of("username", "fixture"));
        byte[] wrongAccount = seal(challenge, Map.of("username", "different"));
        assertThrows(ServiceException.class, () -> envelope.open(ADMIN_LOGIN, wrongAccount));
        assertThrows(ServiceException.class, () -> envelope.open(ADMIN_RESET, raw));
        TenantContextHolder.setTenantId(8L);
        assertThrows(ServiceException.class, () -> envelope.open(ADMIN_LOGIN, raw));
        TenantContextHolder.setTenantId(7L);
        assertDoesNotThrow(() -> envelope.open(ADMIN_LOGIN, raw));
        assertThrows(ServiceException.class, () -> issue(ADMIN_CHANGE, ""));
        actor(42);
        byte[] change = seal(issue(ADMIN_CHANGE, ""), Map.of("oldPassword", "only-fixture"));
        actor(43);
        assertThrows(ServiceException.class, () -> envelope.open(ADMIN_CHANGE, change));
        actor(42);
        assertDoesNotThrow(() -> envelope.open(ADMIN_CHANGE, change));
        TenantContextHolder.clear();
        assertThrows(ServiceException.class, () -> issue(MEMBER_LOGIN, "fixture"));
    }

    @Test
    void oneWinnerUnderConcurrency() throws Exception {
        byte[] raw = seal(issue(ADMIN_LOGIN, "fixture"), Map.of("username", "fixture"));
        var pool = Executors.newFixedThreadPool(4);
        try {
            var futures = IntStream.range(0, 8).mapToObj(i -> pool.submit(() -> {
                try {
                    TenantContextHolder.setTenantId(7L);
                    envelope.open(ADMIN_LOGIN, raw);
                    return 1;
                } catch (ServiceException ignored) {
                    return 0;
                } finally {
                    TenantContextHolder.clear();
                }
            })).toList();
            int wins = 0;
            for (var f : futures) {
                wins += f.get(10, TimeUnit.SECONDS);
            }
            assertEquals(1, wins);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void strictNeedsKeyAndOffIsExplicit() {
        assertThrows(IllegalStateException.class, () -> new PasswordEnvelope(redis, true, false, true, ""));
        var adminOnly = new PasswordEnvelope(redis, true, false, true, key);
        assertTrue(adminOnly.required(ADMIN_LOGIN));
        assertFalse(adminOnly.required(MEMBER_CHANGE));
        assertFalse(adminOnly.issue(false, new PasswordEnvelope.Request(MEMBER_LOGIN.path, "fixture"), "local").required());
        assertThrows(ServiceException.class, () -> adminOnly.issue(true,
                new PasswordEnvelope.Request(MEMBER_LOGIN.path, "fixture"), "local"));
        var response = new MockHttpServletResponse();
        var result = new AdminPasswordChallengeController(adminOnly).challenge(
                new PasswordEnvelope.Request(ADMIN_LOGIN.path, "fixture"), new MockHttpServletRequest(), response);
        assertTrue(result.getData().required());
        assertEquals("no-store", response.getHeader("Cache-Control"));
    }

    @Test
    void annotatedEndpointsAndNoSocialOrSmsScope() {
        var mounted = java.util.stream.Stream.of(AuthController.class, UserProfileController.class)
                .flatMap(c -> java.util.Arrays.stream(c.getDeclaredMethods()))
                .filter(m -> m.isAnnotationPresent(PasswordBody.class))
                .map(m -> m.getAnnotation(PasswordBody.class).value()).toList();
        assertEquals(3, mounted.size());
        assertTrue(mounted.containsAll(List.of(ADMIN_LOGIN, ADMIN_RESET, ADMIN_CHANGE)));
    }

    @Test
    void adminRegistrationHasNoMappingOrChallengeButMemberRegistrationRemains() throws Exception {
        var auth = mock(AdminAuthService.class);
        var controller = new AuthController();
        ReflectionTestUtils.setField(controller, "authService", auth);
        var mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new PasswordEnvelopeAdvice(envelope)).build();
        String path = "/system/auth/register";
        for (var payload : List.of(Map.of("username", "fixture", "password", "synthetic"),
                Map.of("sealedPassword", "synthetic"))) {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsBytes(payload)))
                    .andExpect(status().isNotFound());
        }
        verifyNoInteractions(auth);
        assertThrows(ServiceException.class, () -> envelope.issue(true,
                new PasswordEnvelope.Request(path, "fixture"), "local"));
        assertEquals(MEMBER_REGISTER, PasswordOperation.resolve(false, "/member/auth/register"));
    }

    @Test
    void mvcRestoresExistingLoginDtoOnlyForAnAuthenticatedEnvelope() throws Exception {
        var auth = mock(AdminAuthService.class);
        var controller = new AuthController();
        ReflectionTestUtils.setField(controller, "authService", auth);
        var mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new PasswordEnvelopeAdvice(envelope)).build();
        var body = Map.of("username", "fixture", "password", "synthetic", "captchaVerification", "fixture");
        byte[] raw = seal(issue(ADMIN_LOGIN, "fixture"), body);
        mvc.perform(post(ADMIN_LOGIN.path).contentType(MediaType.APPLICATION_JSON).content(raw))
                .andExpect(status().isOk());
        verify(auth).login(argThat(dto -> dto.getUsername().equals("fixture")
                && dto.getPassword().equals("synthetic") && dto.getCaptchaVerification().equals("fixture")));
        for (byte[] rejected : List.of(raw, JSON.writeValueAsBytes(body), new byte[32769])) {
            var failure = assertThrows(jakarta.servlet.ServletException.class, () ->
                    mvc.perform(post(ADMIN_LOGIN.path).contentType(MediaType.APPLICATION_JSON).content(rejected)));
            assertInstanceOf(ServiceException.class, failure.getCause());
        }
        verifyNoMoreInteractions(auth);
    }

    @Test
    void adminRefreshUsesJsonBodyOnly() throws Exception {
        var auth = mock(AdminAuthService.class);
        var controller = new AuthController();
        ReflectionTestUtils.setField(controller, "authService", auth);
        ReflectionTestUtils.setField(controller, "browserAuthPolicy",
                new cn.iocoder.yudao.module.system.framework.browser.BrowserAuthPolicy(null, null, null, false));
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        String path = "/system/auth/refresh-token";
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).param("refreshToken", "fixture"))
                .andExpect(status().isBadRequest());
        var empty = assertThrows(jakarta.servlet.ServletException.class,
                () -> mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}")));
        assertInstanceOf(ServiceException.class, empty.getCause());
        verifyNoInteractions(auth);
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("refreshToken", "fixture"))))
                .andExpect(status().isOk());
        verify(auth).refreshToken("fixture");
    }

    @Test
    @SuppressWarnings("unchecked")
    void diagnosticsNeverContainUserInputOrExceptionDetails() throws Exception {
        String marker = "SYNTHETIC_SECRET_NOT_FOR_LOGS";
        var request = new MockHttpServletRequest("POST", "/admin-api/system/auth/login");
        request.addHeader(CredentialRequests.REQUEST_ID_HEADER, marker);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        Logger logger = (Logger) LoggerFactory.getLogger(PasswordEnvelope.class);
        ListAppender<ILoggingEvent> capture = new ListAppender<>();
        capture.start();
        logger.addAppender(capture);
        try {
            var ch = issue(ADMIN_LOGIN, marker);
            var body = Map.of("username", marker, "password", marker);
            var raw = seal(new PasswordEnvelope.Challenge(true, ch.nonce(), marker, ch.publicKey()), body);
            var error = assertThrows(ServiceException.class, () -> envelope.open(ADMIN_LOGIN, raw));
            assertFalse(error.getMessage().contains(marker));
            when(redis.execute(any(RedisScript.class), anyList())).thenReturn(121L)
                    .thenThrow(new IllegalStateException(marker));
            assertThrows(ServiceException.class, () -> issue(ADMIN_LOGIN, marker));
            assertThrows(ServiceException.class, () -> issue(ADMIN_LOGIN, marker));
            assertEquals(1, indexes.size());
            assertTrue(capture.list.stream().allMatch(event -> event.getThrowableProxy() == null));
            String output = capture.list.stream().map(ILoggingEvent::getFormattedMessage)
                    .collect(java.util.stream.Collectors.joining("\n"));
            assertFalse(output.contains(marker));
            assertFalse(output.contains(JSON.readTree(raw).get("sealedPassword").textValue()));
            assertTrue(output.contains(CredentialRequests.traceId(request)));
            assertTrue(output.contains("WRONG_KID"));
            assertTrue(output.contains("CHALLENGE_RATE_LIMIT"));
            assertTrue(output.contains("REDIS_UNAVAILABLE"));
        } finally {
            logger.detachAppender(capture);
            capture.stop();
            RequestContextHolder.resetRequestAttributes();
        }
    }

    // 可选的真实跨库联调：只向 node 子进程传临时公钥、挑战和合成表单，不导出测试私钥。
    @Test
    @EnabledIfEnvironmentVariable(named = "PASSWORD_UI_WORKSPACE", matches = ".+")
    void actualAdminAndStorefrontWebCrypto() throws Exception {
        Path root = Path.of(System.getenv("PASSWORD_UI_WORKSPACE"));
        actor(88);
        for (PasswordOperation op : values()) {
            String account = op.accountField == null ? "" : "fixture";
            var body = op.accountField == null ? Map.of("oldPassword", "old-test", "newPassword", "new-test")
                    : Map.of(op.accountField, account, "password", "test-用例");
            var challenge = issue(op, account);
            String helper = root.resolve(op.admin ? "admin/src/api/login/passwordProtocol.ts"
                    : "app/sheep/api/member/password-envelope.mjs").toUri().toString();
            String script = "import { " + (op.admin ? "protectPassword" : "sealPassword")
                    + " as seal } from '" + helper + "'; import {readFileSync} from 'node:fs';"
                    + "const args=JSON.parse(readFileSync(0,'utf8')); process.stdout.write(JSON.stringify(await seal(...args)));";
            Process node = new ProcessBuilder("node", "--input-type=module", "-e", script).start();
            try (var stdin = node.getOutputStream()) {
                stdin.write(JSON.writeValueAsBytes(List.of(challenge, body)));
            }
            assertTrue(node.waitFor(10, TimeUnit.SECONDS));
            assertEquals(0, node.exitValue(), () -> "Node WebCrypto contract failed for " + op);
            byte[] raw = node.getInputStream().readAllBytes();
            assertEquals(JSON.valueToTree(body), JSON.readTree(envelope.open(op, raw)));
        }
    }
}
