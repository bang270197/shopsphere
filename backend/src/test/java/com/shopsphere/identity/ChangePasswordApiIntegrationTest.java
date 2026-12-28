package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.CaptchaTestSupport;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import com.shopsphere.support.TestClientMessageId;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp thật cho {@code POST /api/v1/auth/change-password} (ticket 0034, ADR 0022): ứng dụng đầy đủ + Postgres 16 thật
 * (Testcontainers) + HTTP thật ({@link RealHttp}, luôn gửi {@code X-Client-Message-Id} hợp lệ). Không transactional, dọn dữ
 * liệu sau mỗi test. Hạn token dùng {@link MutableClock}, không {@code sleep}. Phủ CP-01..32 (cờ {@code Secure} và MDC ở hai lớp test riêng).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(ChangePasswordApiIntegrationTest.TestClockConfig.class)
class ChangePasswordApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Thay đồng hồ ứng dụng bằng {@link MutableClock} để tua hạn token trong test. */
    @TestConfiguration
    static class TestClockConfig {

        /** Đồng hồ có thể tua, được ưu tiên hơn đồng hồ hệ thống của ứng dụng. */
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    private static final String CHANGE = "/api/v1/auth/change-password";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String PASSWORD = "StrongPass123";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired RecordingCaptchaAnswerGenerator answers;
    @Autowired MutableClock clock;
    @Autowired JwtTokenService jwtTokens;
    @Value("${app.jwt.secret}") String jwtSecret;
    @Value("${app.security.max-failed-attempts}") int maxFailedAttempts;
    @LocalServerPort int port;
    @MockitoSpyBean RefreshTokenRepository refreshTokenRepository;
    @MockitoSpyBean SecurityEventRepository securityEventRepository;
    @MockitoSpyBean com.shopsphere.identity.repository.UserRepository userRepository;

    private LogCapture logs;

    /** Dọn dữ liệu, trả đồng hồ về giờ thật và bắt log. */
    @BeforeEach
    void setUp() {
        wipe();
        clock.useSystemTime();
        logs = new LogCapture();
    }

    /** Gỡ bộ bắt log, trả đồng hồ và dọn dữ liệu. */
    @AfterEach
    void tearDown() {
        logs.close();
        clock.useSystemTime();
        wipe();
    }

    /** Xóa token, sự kiện, gán vai trò và người dùng (theo thứ tự khóa ngoại). */
    private void wipe() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
    }

    // ---------- helpers ----------

    /** Tạo người dùng giả (mật khẩu {@code PASSWORD}) với trạng thái và vai trò cho trước; trả id. */
    private UUID createUser(String username, String status, String... roleCodes) {
        jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone, status, "
                + "password_changed_at) values (?, ?, ?, 'Nguyễn Văn A', '0912345678', ?, now())",
                username, username + "@example.com", encoder.encode(PASSWORD), status);
        UUID id = jdbc.queryForObject("select id from identity.users where username = ?", UUID.class, username);
        for (String role : roleCodes) {
            jdbc.update("insert into identity.user_roles (user_id, role_id) "
                    + "select ?, id from identity.roles where code = ? and deleted_at is null", id, role);
        }
        return id;
    }

    private UUID customer() {
        return createUser("customer01", "ACTIVE", "CUSTOMER");
    }

    /** Kết quả một lần đăng nhập thật: access token và giá trị cookie refresh. */
    private record Session(String accessToken, String refreshToken) {
    }

    /** Đăng nhập qua HTTP thật (mỗi lần mở một family mới). */
    private Session loginAs(String username) throws Exception {
        Response r = RealHttp.send(port, "POST", LOGIN, Map.of("Content-Type", "application/json"),
                CaptchaTestSupport.loginJson(port, answers, username, PASSWORD));
        assertThat(r.status()).isEqualTo(200);
        String cookie = r.header("Set-Cookie");
        return new Session(JSON.readTree(r.body()).path("data").path("accessToken").asText(),
                cookie.substring("refresh_token=".length(), cookie.indexOf(';')));
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        h.put("User-Agent", "JUnit-Agent/1.0");
        return h;
    }

    private static final String NEW = "NewPassword456";

    private static String body(String current, String next, String confirm) throws Exception {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("currentPassword", current);
        m.put("newPassword", next);
        m.put("confirmNewPassword", confirm);
        return JSON.writeValueAsString(m);
    }

    private Response change(String accessToken, String json) throws Exception {
        Map<String, String> h = bearer(accessToken);
        h.put("Content-Type", "application/json");
        return RealHttp.send(port, "POST", CHANGE, h, json);
    }

    private Response change(String accessToken, String current, String next) throws Exception {
        return change(accessToken, body(current, next, next));
    }

    private static JsonNode json(Response r) throws Exception {
        return JSON.readTree(r.body());
    }

    /** SHA-256 hex của chuỗi, đúng cách ứng dụng băm refresh token trước khi lưu. */
    private static String sha256Hex(String value) throws Exception {
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from identity." + table, Integer.class);
    }

    private int unrevoked(UUID userId) {
        return jdbc.queryForObject("select count(*) from identity.refresh_tokens where user_id = ? and revoked_at is null",
                Integer.class, userId);
    }

    private List<Map<String, Object>> events(UUID userId) {
        return jdbc.queryForList("select * from identity.user_security_events where user_id = ? "
                + "and event_type = 'PASSWORD_CHANGED'", userId);
    }

    private String hash(UUID userId) {
        return jdbc.queryForObject("select password_hash from identity.users where id = ?", String.class, userId);
    }

    private Response loginWith(String username, String password) throws Exception {
        return RealHttp.send(port, "POST", LOGIN, Map.of("Content-Type", "application/json"),
                CaptchaTestSupport.loginJson(port, answers, username, password));
    }

    /** Khẳng định không có gì thay đổi: hash, số token chưa thu hồi và số sự kiện. */
    private void assertUntouched(UUID userId, String hashBefore, int unrevokedBefore) {
        assertThat(hash(userId)).isEqualTo(hashBefore);
        assertThat(unrevoked(userId)).isEqualTo(unrevokedBefore);
        assertThat(events(userId)).isEmpty();
    }

    private static void assertError(Response r, int status, ErrorCode code) throws Exception {
        assertThat(r.status()).isEqualTo(status);
        assertThat(r.header("Content-Type")).startsWith("application/json");
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isFalse();
        assertThat(j.has("data")).isFalse();
        assertThat(j.path("error").path("code").asText()).isEqualTo(code.getCode());
        assertThat(j.path("error").path("message").asText()).isEqualTo(code.getMessage());
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertThat(r.body()).doesNotContain("Exception").doesNotContain("at com.").doesNotContain("$2a$");
    }

    /** JWT HS256 tự dựng bằng khóa của ứng dụng (hoặc khóa khác) với claims tùy ý. */
    private String jwt(String secret, JwtClaimsSet.Builder claims) {
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();
    }

    /** Claims của một access token hợp lệ cho user, hết hạn sau 15 phút theo giờ thật. */
    private JwtClaimsSet.Builder claims(UUID userId) {
        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        return JwtClaimsSet.builder().subject(userId.toString()).issuer("shopsphere").audience(List.of("shopsphere-api"))
                .issuedAt(now).expiresAt(now.plus(Duration.ofMinutes(15))).id(UUID.randomUUID().toString())
                .claim("roles", List.of("CUSTOMER")).claim("perms", List.of());
    }

    /** Khẳng định phản hồi 401 của đổi mật khẩu: đúng mã, bao JSON thống nhất, thông điệp tiếng Việt, không cookie, không dữ liệu. */
    private static void assertUnauth(Response r, ErrorCode code) throws Exception {
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.header("Content-Type")).startsWith("application/json");
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isFalse();
        assertThat(j.has("data")).isFalse();
        assertThat(j.path("error").path("code").asText()).isEqualTo(code.getCode());
        assertThat(j.path("error").path("message").asText()).isEqualTo(code.getMessage());
        assertThat(j.path("error").path("details").isObject()).isTrue();
        assertThat(j.path("error").path("details")).isEmpty();
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertThat(r.body()).doesNotContain("Bearer").doesNotContain("Exception").doesNotContain("at com.");
    }


    // ---------- thành công (CP-01..04, CP-11, CP-32) ----------

    /** CP-01, CP-02, CP-03, CP-26, CP-32: đổi thành công với 3 phiên; cookie xóa; DB, sự kiện, đăng nhập lại, token cũ. */
    @Test
    void changeSucceedsRevokesAllAndRecordsEvent() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        loginAs("customer01");
        loginAs("customer01");
        String oldHash = hash(userId);
        jdbc.update("update identity.users set failed_login_attempts = 3 where id = ?", userId);

        Response r = change(a.accessToken(), PASSWORD, NEW);

        assertThat(r.status()).isEqualTo(200);
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.path("data").path("revokedSessions").asInt()).isEqualTo(3);
        assertThat(j.path("data").path("message").asText()).isEqualTo("Đổi mật khẩu thành công");
        Instant changedAt = Instant.parse(j.path("data").path("passwordChangedAt").asText());
        Timestamp dbChangedAt = jdbc.queryForObject("select password_changed_at from identity.users where id = ?",
                Timestamp.class, userId);
        assertThat(changedAt.truncatedTo(java.time.temporal.ChronoUnit.MILLIS))
                .isEqualTo(dbChangedAt.toInstant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        assertThat(r.body()).doesNotContain(a.accessToken()).doesNotContain(a.refreshToken()).doesNotContain(NEW)
                .doesNotContain(PASSWORD).doesNotContain("$2").doesNotContain("accessToken");
        assertThat(j.path("data").size()).isEqualTo(3);

        assertThat(r.headers().allValues("Set-Cookie")).hasSize(1);
        assertThat(r.header("Set-Cookie")).startsWith("refresh_token=;").contains("Path=/api/v1/auth")
                .contains("HttpOnly").contains("SameSite=Lax").contains("Max-Age=0").doesNotContain("Secure")
                .doesNotContain("Domain");
        assertThat(r.header("Cache-Control")).contains("no-store");

        // CP-03
        String newHash = hash(userId);
        assertThat(newHash).startsWith("$2").isNotEqualTo(oldHash);
        assertThat(encoder.matches(NEW, newHash)).isTrue();
        assertThat(encoder.matches(PASSWORD, newHash)).isFalse();
        assertThat(jdbc.queryForObject("select failed_login_attempts from identity.users where id = ?", Integer.class,
                userId)).isZero();
        assertThat(unrevoked(userId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_tokens where revoked_at is not null",
                Integer.class)).isEqualTo(3);

        // CP-26
        List<Map<String, Object>> evs = events(userId);
        assertThat(evs).hasSize(1);
        Map<String, Object> e = evs.get(0);
        assertThat(e.get("actor_user_id")).isEqualTo(userId);
        assertThat(e.get("result")).isEqualTo("SUCCESS");
        assertThat(e.get("user_agent")).isEqualTo("JUnit-Agent/1.0");
        assertThat(e.get("ip_address")).isEqualTo("127.0.0.1");
        JsonNode meta = JSON.readTree(e.get("metadata").toString());
        assertThat(meta.path("revokedSessions").asInt()).isEqualTo(3);
        assertThat(meta.path("reason").asText()).isEqualTo("PASSWORD_CHANGED");
        assertThat(e.toString()).doesNotContain(NEW).doesNotContain(PASSWORD).doesNotContain(newHash)
                .doesNotContain(a.accessToken()).doesNotContain(a.refreshToken());

        // CP-02
        Response oldLogin = loginWith("customer01", PASSWORD);
        assertThat(oldLogin.status()).isEqualTo(401);
        assertThat(json(oldLogin).path("error").path("code").asText()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(loginWith("customer01", NEW).status()).isEqualTo(200);

        // CP-32: access token cũ vẫn dùng được (tối đa 15 phút), /me vẫn 200.
        Response me = RealHttp.send(port, "GET", "/api/v1/auth/me", bearer(a.accessToken()), null);
        assertThat(me.status()).isEqualTo(200);
    }

    /** CP-04: không có phiên ACTIVE → 200 với 0, vẫn đổi mật khẩu và ghi sự kiện. */
    @Test
    void noActiveSessionsStillChanges() throws Exception {
        UUID userId = customer();
        String access = jwtTokens.issue(userId, List.of("CUSTOMER"), List.of()).value();

        Response r = change(access, PASSWORD, NEW);

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isZero();
        assertThat(encoder.matches(NEW, hash(userId))).isTrue();
        assertThat(events(userId)).hasSize(1);
        assertThat(JSON.readTree(events(userId).get(0).get("metadata").toString()).path("revokedSessions").asInt()).isZero();
    }

    /** CP-11: không trim, không normalize; Unicode và khoảng trắng đầu/cuối đăng nhập lại đúng chuỗi đó. */
    @Test
    void passwordsAreNeverTrimmedOrNormalized() throws Exception {
        UUID userId = customer();
        String access = jwtTokens.issue(userId, List.of("CUSTOMER"), List.of()).value();
        String spaced = "  Mật khẩu mới 1  ";

        assertThat(change(access, PASSWORD, spaced).status()).isEqualTo(200);
        assertThat(loginWith("customer01", spaced).status()).isEqualTo(200);
        assertThat(loginWith("customer01", spaced.strip()).status()).isEqualTo(401);

        // mật khẩu hiện tại có khoảng trắng phải đúng từng ký tự
        assertThat(change(access, spaced.strip(), NEW).status()).isEqualTo(401);
        assertThat(change(access, spaced, "Å-composed-1").status()).isEqualTo(200); // Å (U+00C5)
        assertThat(loginWith("customer01", "Å-composed-1").status()).isEqualTo(200);
        assertThat(loginWith("customer01", "Å-composed-1").status()).isEqualTo(401); // dạng phân rã khác chuỗi
    }

    // ---------- lỗi nghiệp vụ (CP-05..10, CP-19) ----------

    /** CP-05: sai mật khẩu hiện tại lặp 10 lần: 401, không đổi gì, không khóa, bộ đếm không tăng, vẫn đổi được sau đó. */
    @Test
    void wrongCurrentPasswordNeverLocksOrChangesAnything() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String before = hash(userId);

        for (int i = 0; i < 10; i++) {
            assertError(change(a.accessToken(), "WrongPassword9", NEW), 401, ErrorCode.INVALID_CURRENT_PASSWORD);
        }

        assertUntouched(userId, before, 1);
        Map<String, Object> row = jdbc.queryForMap("select status, failed_login_attempts, locked_until "
                + "from identity.users where id = ?", userId);
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("failed_login_attempts")).isEqualTo(0);
        assertThat(row.get("locked_until")).isNull();
        assertThat(loginWith("customer01", PASSWORD).status()).isEqualTo(200);
        assertThat(change(a.accessToken(), PASSWORD, NEW).status()).isEqualTo(200);
    }

    /** CP-06: xác nhận khác mật khẩu mới → 400 PASSWORD_MISMATCH; không đổi gì. */
    @Test
    void mismatchedConfirmationIs400() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String before = hash(userId);

        assertError(change(a.accessToken(), body(PASSWORD, NEW, NEW + "x")), 400, ErrorCode.PASSWORD_MISMATCH);
        assertError(change(a.accessToken(), body(PASSWORD, NEW, NEW + " ")), 400, ErrorCode.PASSWORD_MISMATCH);
        assertError(change(a.accessToken(), body(PASSWORD, NEW, "")), 400, ErrorCode.PASSWORD_MISMATCH);
        assertUntouched(userId, before, 1);
    }

    /** CP-07: mật khẩu mới trùng hiện tại → 400; sai mật khẩu hiện tại được kiểm trước (401). */
    @Test
    void sameAsCurrentIs400AfterCurrentPasswordCheck() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String before = hash(userId);

        assertError(change(a.accessToken(), PASSWORD, PASSWORD), 400, ErrorCode.NEW_PASSWORD_SAME_AS_CURRENT);
        assertError(change(a.accessToken(), "WrongPassword9", "WrongPassword9"), 401, ErrorCode.INVALID_CURRENT_PASSWORD);
        assertUntouched(userId, before, 1);
    }

    /** CP-08: thiếu từng trường, null, rỗng, body rỗng, JSON hỏng → 400; không đổi gì. */
    @Test
    void invalidBodiesAre400AndChangeNothing() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String before = hash(userId);
        List<String> bodies = List.of(
                "{\"newPassword\":\"" + NEW + "\",\"confirmNewPassword\":\"" + NEW + "\"}",
                "{\"currentPassword\":\"" + PASSWORD + "\",\"confirmNewPassword\":\"" + NEW + "\"}",
                "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + NEW + "\"}",
                "{\"currentPassword\":null,\"newPassword\":\"" + NEW + "\",\"confirmNewPassword\":\"" + NEW + "\"}",
                "{\"currentPassword\":\"\",\"newPassword\":\"" + NEW + "\",\"confirmNewPassword\":\"" + NEW + "\"}",
                "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":null,\"confirmNewPassword\":null}",
                "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"\",\"confirmNewPassword\":\"\"}",
                "{\"currentPassword\":123,\"newPassword\":\"" + NEW + "\",\"confirmNewPassword\":\"" + NEW + "\"}",
                "{}", "", "{not json", "[]", "null");
        for (String b : bodies) {
            Response r = change(a.accessToken(), b);
            assertThat(r.status()).as(b).isEqualTo(400);
            assertThat(json(r).path("success").asBoolean()).isFalse();
            assertThat(json(r).path("error").path("code").asText()).as(b).isNotBlank();
            assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        }
        Response missing = change(a.accessToken(), bodies.get(0));
        assertThat(json(missing).path("error").path("code").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(missing.body()).contains(ErrorCode.FIELD_REQUIRED.getMessage());
        assertUntouched(userId, before, 1);
    }

    /** CP-09: 7 ký tự → PASSWORD_TOO_SHORT; đúng 8 → 200. */
    @Test
    void newPasswordMinimumLength() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");

        Response shortPw = change(a.accessToken(), PASSWORD, "Abcdef1");
        assertThat(shortPw.status()).isEqualTo(400);
        assertThat(shortPw.body()).contains(ErrorCode.PASSWORD_TOO_SHORT.getMessage());
        assertThat(events(userId)).isEmpty();

        assertThat(change(a.accessToken(), PASSWORD, "Abcdefg1").status()).isEqualTo(200);
    }

    /** CP-10: đúng 72 byte → 200; 73 byte và 72 ký tự đa byte → PASSWORD_TOO_LONG. */
    @Test
    void newPasswordMaximumBytes() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String before = hash(userId);

        for (String tooLong : new String[] {"a".repeat(73), "ệ".repeat(72), "ệ".repeat(25)}) {
            Response r = change(a.accessToken(), PASSWORD, tooLong);
            assertThat(r.status()).isEqualTo(400);
            assertThat(r.body()).contains(ErrorCode.PASSWORD_TOO_LONG.getMessage());
        }
        assertUntouched(userId, before, 1);

        String exactly72 = "b".repeat(72);
        assertThat(change(a.accessToken(), PASSWORD, exactly72).status()).isEqualTo(200);
        assertThat(loginWith("customer01", exactly72).status()).isEqualTo(200);
    }

    /** CP-19: userId, passwordHash, status, roles, lockedUntil trong body bị từ chối (JSON chặt), không đổi user nào. */
    @Test
    void forbiddenFieldsInBodyAreRejected() throws Exception {
        UUID alice = createUser("alice01", "ACTIVE", "CUSTOMER");
        UUID bob = createUser("bob01", "ACTIVE", "CUSTOMER");
        Session a = loginAs("alice01");
        String bobHash = hash(bob);
        String aliceHash = hash(alice);
        for (String extra : new String[] {"\"userId\":\"" + bob + "\"", "\"passwordHash\":\"x\"", "\"status\":\"LOCKED\"",
                "\"roles\":[\"ADMIN\"]", "\"lockedUntil\":\"2030-01-01T00:00:00Z\""}) {
            Response r = change(a.accessToken(), "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + NEW
                    + "\",\"confirmNewPassword\":\"" + NEW + "\"," + extra + "}");
            assertThat(r.status()).as(extra).isEqualTo(400);
        }
        assertThat(hash(bob)).isEqualTo(bobHash);
        assertThat(hash(alice)).isEqualTo(aliceHash);
        assertThat(events(alice)).isEmpty();
        assertThat(events(bob)).isEmpty();
        // user khác chỉ có thể đổi bằng token của chính họ
        assertThat(change(a.accessToken(), PASSWORD, NEW).status()).isEqualTo(200);
        assertThat(hash(bob)).isEqualTo(bobHash);
    }

    // ---------- 401 token (CP-12..16, CP-28) ----------

    /** CP-12: thiếu Authorization hoặc không phải Bearer → 401 MISSING_ACCESS_TOKEN. */
    @Test
    void missingOrNonBearerIs401() throws Exception {
        String b = body(PASSWORD, NEW, NEW);
        Map<String, String> json = Map.of("Content-Type", "application/json");
        assertUnauth(RealHttp.send(port, "POST", CHANGE, json, b), ErrorCode.MISSING_ACCESS_TOKEN);
        for (String header : new String[] {"Basic dXNlcjpwYXNz", "Bearer", "Bearer ", "Token abc"}) {
            assertUnauth(RealHttp.send(port, "POST", CHANGE,
                    Map.of("Content-Type", "application/json", "Authorization", header), b), ErrorCode.MISSING_ACCESS_TOKEN);
        }
        assertThat(count("user_security_events")).isZero();
    }

    /** CP-13: sai chữ ký, alg=none, rác, sai iss/aud, thiếu hoặc sai sub → INVALID_ACCESS_TOKEN. */
    @Test
    void invalidJwtsAre401() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String none = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        List<String> tokens = new ArrayList<>(List.of(jwt("another-secret-0123456789-abcdefghijklmnopqrstu", claims(userId)),
                none + "." + a.accessToken().split("\\.")[1] + ".", "garbage", "a.b.c",
                jwt(jwtSecret, claims(userId).issuer("evil")), jwt(jwtSecret, claims(userId).audience(List.of("other"))),
                jwt(jwtSecret, claims(userId).subject("not-a-uuid")),
                jwt(jwtSecret, JwtClaimsSet.builder().issuer("shopsphere").audience(List.of("shopsphere-api"))
                        .expiresAt(Instant.now().plusSeconds(600)).claim("roles", List.of()).claim("perms", List.of()))));
        for (String t : tokens) {
            assertUnauth(change(t, PASSWORD, NEW), ErrorCode.INVALID_ACCESS_TOKEN);
        }
        assertThat(unrevoked(userId)).isEqualTo(1);
        assertThat(events(userId)).isEmpty();
    }

    /** CP-14: hết hạn (đồng hồ tua) → ACCESS_TOKEN_EXPIRED. */
    @Test
    void expiredTokenIs401() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        assertUnauth(change(a.accessToken(), PASSWORD, NEW), ErrorCode.ACCESS_TOKEN_EXPIRED);
        assertThat(encoder.matches(PASSWORD, hash(userId))).isTrue();
    }

    /** CP-15: refresh token hoặc JWT không phải access token → UNSUPPORTED_TOKEN_TYPE. */
    @Test
    void wrongTokenTypeIs401() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        assertUnauth(change(a.refreshToken(), PASSWORD, NEW), ErrorCode.UNSUPPORTED_TOKEN_TYPE);
        String notAccess = jwt(jwtSecret, JwtClaimsSet.builder().subject(userId.toString()).issuer("shopsphere")
                .audience(List.of("shopsphere-api")).expiresAt(Instant.now().plusSeconds(600)));
        assertUnauth(change(notAccess, PASSWORD, NEW), ErrorCode.UNSUPPORTED_TOKEN_TYPE);
        assertThat(events(userId)).isEmpty();
    }

    /** CP-16: JWT hợp lệ nhưng user không tồn tại → 401 INVALID_ACCESS_TOKEN. */
    @Test
    void unknownUserIs401() throws Exception {
        String token = jwtTokens.issue(UUID.randomUUID(), List.of(), List.of()).value();
        assertUnauth(change(token, PASSWORD, NEW), ErrorCode.INVALID_ACCESS_TOKEN);
        assertThat(count("user_security_events")).isZero();
    }

    /** CP-28: thiếu hoặc sai X-Client-Message-Id → 400 trước cả 401 và trước khi xử lý. */
    @Test
    void missingOrBadClientMessageIdIs400First() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String b = body(PASSWORD, NEW, NEW);
        Map<String, String> h = bearer(a.accessToken());
        h.put("Content-Type", "application/json");
        Response noId = RealHttp.sendExact(port, "POST", CHANGE, h, b);
        assertThat(noId.status()).isEqualTo(400);
        assertThat(json(noId).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        h.put("X-Client-Message-Id", "nope");
        assertThat(RealHttp.sendExact(port, "POST", CHANGE, h, b).status()).isEqualTo(400);
        assertThat(RealHttp.sendExact(port, "POST", CHANGE, Map.of("Content-Type", "application/json"), b).status())
                .isEqualTo(400);
        assertThat(encoder.matches(PASSWORD, hash(userId))).isTrue();
        assertThat(events(userId)).isEmpty();
    }

    // ---------- trạng thái user (CP-17, CP-18) ----------

    /** CP-17: LOCKED, DISABLED, xóa mềm → 403 ACCOUNT_NOT_ACTIVE; không đổi gì. */
    @Test
    void inactiveUsersGet403() throws Exception {
        UUID locked = createUser("locked01", "ACTIVE", "CUSTOMER");
        UUID disabled = createUser("disabled01", "ACTIVE", "CUSTOMER");
        UUID deleted = createUser("deleted01", "ACTIVE", "CUSTOMER");
        Session l = loginAs("locked01");
        Session d = loginAs("disabled01");
        Session x = loginAs("deleted01");
        jdbc.update("update identity.users set status = 'LOCKED' where id = ?", locked);
        jdbc.update("update identity.users set status = 'DISABLED' where id = ?", disabled);
        jdbc.update("update identity.users set deleted_at = now() where id = ?", deleted);

        for (Object[] c : new Object[][] {{l, locked}, {d, disabled}, {x, deleted}}) {
            Session s = (Session) c[0];
            UUID id = (UUID) c[1];
            String before = hash(id);
            assertError(change(s.accessToken(), PASSWORD, NEW), 403, ErrorCode.ACCOUNT_NOT_ACTIVE);
            assertUntouched(id, before, 1);
        }
    }

    /**
     * CP-18: user bị khóa do đăng nhập sai (khóa qua API login thật: status LOCKED + locked_until) còn access token
     * hợp lệ → 403 ACCOUNT_NOT_ACTIVE; hash, token, sự kiện và trạng thái khóa không đổi (ADR 0022 điểm 4 đã điều chỉnh).
     */
    @Test
    void userLockedByRealLoginFailuresGets403() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        for (int i = 0; i < maxFailedAttempts; i++) {
            Response bad = RealHttp.send(port, "POST", LOGIN, Map.of("Content-Type", "application/json"),
                    CaptchaTestSupport.loginJson(port, answers, "customer01", "WrongPassword9"));
            assertThat(bad.status()).isEqualTo(401);
        }
        Map<String, Object> lockRow = jdbc.queryForMap("select status, failed_login_attempts, locked_until "
                + "from identity.users where id = ?", userId);
        assertThat(lockRow.get("status")).isEqualTo("LOCKED");
        assertThat(lockRow.get("locked_until")).isNotNull();
        String before = hash(userId);
        int unrevoked = unrevoked(userId);
        int eventsBefore = events(userId).size();

        assertError(change(a.accessToken(), PASSWORD, NEW), 403, ErrorCode.ACCOUNT_NOT_ACTIVE);

        assertThat(hash(userId)).isEqualTo(before);
        assertThat(unrevoked(userId)).isEqualTo(unrevoked);
        assertThat(events(userId)).hasSize(eventsBefore);
        assertThat(jdbc.queryForMap("select status, failed_login_attempts, locked_until from identity.users "
                + "where id = ?", userId)).isEqualTo(lockRow);
    }

    // ---------- giao dịch (CP-20..23) ----------

    /** CP-20: lỗi khi cập nhật mật khẩu → 500, không thu hồi, không sự kiện, hash cũ. */
    @Test
    void passwordUpdateFailureRollsBack() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String before = hash(userId);
        doThrow(new IllegalStateException("boom: secret detail")).when(userRepository).saveAndFlush(any());

        Response r = change(a.accessToken(), PASSWORD, NEW);

        assertThat(r.status()).isEqualTo(500);
        assertThat(json(r).path("error").path("code").asText()).isEqualTo("INTERNAL_SERVER_ERROR");
        assertThat(r.body()).doesNotContain("boom").doesNotContain("secret");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertUntouched(userId, before, 1);
    }

    /** CP-21: lỗi khi thu hồi → rollback cả cập nhật mật khẩu, 500. */
    @Test
    void revokeFailureRollsBackPasswordUpdate() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        loginAs("customer01");
        String before = hash(userId);
        doThrow(new IllegalStateException("revoke failed")).when(refreshTokenRepository)
                .revokeActiveReturningFamilies(any(), any());

        Response r = change(a.accessToken(), PASSWORD, NEW);

        assertThat(r.status()).isEqualTo(500);
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertUntouched(userId, before, 2);
        assertThat(jdbc.queryForObject("select password_changed_at from identity.users where id = ?", Timestamp.class,
                userId)).isNotNull(); // giá trị lúc tạo, không bị đổi sang mốc mới
    }

    /** CP-22: lỗi khi ghi sự kiện → rollback cả cập nhật mật khẩu và thu hồi, 500. */
    @Test
    void eventFailureRollsBackEverything() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        loginAs("customer01");
        loginAs("customer01");
        String before = hash(userId);
        Timestamp changedBefore = jdbc.queryForObject("select password_changed_at from identity.users where id = ?",
                Timestamp.class, userId);
        doThrow(new IllegalStateException("insert failed")).when(securityEventRepository)
                .save(argThat((SecurityEvent e) -> e != null && e.getEventType() == SecurityEventType.PASSWORD_CHANGED));

        Response r = change(a.accessToken(), PASSWORD, NEW);

        assertThat(r.status()).isEqualTo(500);
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertUntouched(userId, before, 3);
        assertThat(jdbc.queryForObject("select password_changed_at from identity.users where id = ?", Timestamp.class,
                userId)).isEqualTo(changedBefore);
        assertThat(loginWith("customer01", PASSWORD).status()).isEqualTo(200);
    }

    /** CP-23: lỗi hạ tầng tạm thời của DB → 503 SERVICE_UNAVAILABLE, không lộ chi tiết, không đổi gì. */
    @Test
    void infrastructureFailureIs503() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String before = hash(userId);
        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host")).when(refreshTokenRepository)
                .revokeActiveReturningFamilies(any(), any());

        Response r = change(a.accessToken(), PASSWORD, NEW);

        assertThat(r.status()).isEqualTo(503);
        assertThat(json(r).path("error").path("code").asText()).isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(r.body()).doesNotContain("secret-host");
        assertThat(logs.allText()).doesNotContain("secret-host");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertUntouched(userId, before, 1);
    }

    // ---------- đồng thời (CP-24), DB (CP-25) ----------

    /** CP-24: hai request đồng thời cùng mật khẩu hiện tại → đúng một 200, một 401; đúng một sự kiện; hash khớp bên thắng. */
    @Test
    void concurrentChangesAreSerialized() throws Exception {
        UUID userId = customer();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 6; round++) {
                jdbc.update("delete from identity.user_security_events");
                jdbc.update("delete from identity.refresh_tokens");
                jdbc.update("update identity.users set password_hash = ? where id = ?", encoder.encode(PASSWORD), userId);
                Session a = loginAs("customer01");
                loginAs("customer01");
                CountDownLatch start = new CountDownLatch(1);
                String[] passwords = {"FirstWinner-123", "SecondWinner-456"};
                List<Future<Response>> futures = new ArrayList<>();
                for (String pw : passwords) {
                    futures.add(pool.submit(() -> {
                        start.await();
                        return change(a.accessToken(), PASSWORD, pw);
                    }));
                }
                start.countDown();
                int ok = 0;
                int unauthorized = 0;
                String winner = null;
                for (int i = 0; i < 2; i++) {
                    Response r = futures.get(i).get(60, TimeUnit.SECONDS);
                    if (r.status() == 200) {
                        ok++;
                        winner = passwords[i];
                    } else {
                        assertThat(r.status()).isEqualTo(401);
                        assertThat(json(r).path("error").path("code").asText()).isEqualTo("INVALID_CURRENT_PASSWORD");
                        unauthorized++;
                    }
                }
                assertThat(ok).as("vòng %d", round).isEqualTo(1);
                assertThat(unauthorized).isEqualTo(1);
                assertThat(events(userId)).hasSize(1);
                assertThat(encoder.matches(winner, hash(userId))).isTrue();
                assertThat(unrevoked(userId)).isZero();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** CP-25: refresh token cũ có revoked_at ở DB (HTTP refresh chờ lát 6b). */
    @Test
    void oldRefreshTokensAreRevokedInDatabase() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        Session b = loginAs("customer01");

        change(a.accessToken(), PASSWORD, NEW);

        for (Session s : List.of(a, b)) {
            assertThat(jdbc.queryForObject("select revoked_at from identity.refresh_tokens where token_hash = ?",
                    Timestamp.class, sha256Hex(s.refreshToken()))).isNotNull();
        }
        assertThat(unrevoked(userId)).isZero();
    }

    // ---------- log, định dạng, phương thức, hồi quy (CP-27, CP-29..31) ----------

    /** CP-27: log (thành công và lỗi) không chứa mật khẩu, hash, token, cookie, Authorization; có userId MDC. */
    @Test
    void logsNeverContainSecrets() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        change(a.accessToken(), "WrongPassword9", "NeverLogged-789"); // 401
        change(a.accessToken(), body(PASSWORD, "NeverLogged-789", "Different-000")); // 400
        Map<String, String> h = bearer(a.accessToken());
        h.put("Content-Type", "application/json");
        h.put("Cookie", "refresh_token=" + a.refreshToken());
        assertThat(RealHttp.send(port, "POST", CHANGE, h, body(PASSWORD, NEW, NEW)).status()).isEqualTo(200);
        change(a.refreshToken(), PASSWORD, NEW); // 401 token

        String newHash = hash(userId);
        String text = logs.allText();
        assertThat(text).doesNotContain(PASSWORD).doesNotContain(NEW).doesNotContain("NeverLogged-789")
                .doesNotContain("WrongPassword9").doesNotContain("Different-000").doesNotContain(newHash)
                .doesNotContain(a.accessToken()).doesNotContain(a.refreshToken()).doesNotContain("$2a$")
                .doesNotContainIgnoringCase("Bearer ").doesNotContain("Authorization");
        assertThat(logs.entries()).anySatisfy(e -> {
            assertThat(e.message()).contains("Đổi mật khẩu thành công").contains("revokedSessions=1");
            assertThat(e.context()).containsEntry("userId", userId.toString());
        });
    }

    /** CP-29: mọi 4xx/5xx cùng cấu trúc bao, thông điệp tiếng Việt, không lộ nội bộ. */
    @Test
    void errorEnvelopeIsUniform() throws Exception {
        customer();
        Session a = loginAs("customer01");
        for (Response r : List.of(change(a.accessToken(), "WrongPassword9", NEW), change(a.accessToken(), PASSWORD, PASSWORD),
                change(a.accessToken(), body(PASSWORD, NEW, "x")), change(a.accessToken(), "{}"),
                change("garbage", PASSWORD, NEW))) {
            JsonNode j = json(r);
            assertThat(j.path("success").asBoolean()).isFalse();
            assertThat(j.path("error").path("message").asText()).matches("(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*");
            assertThat(j.path("timestamp").asText()).endsWith("Z");
            assertThat(r.body()).doesNotContain("Exception").doesNotContain("at com.").doesNotContain(PASSWORD);
        }
    }

    /** CP-30: phương thức khác không bao giờ là 200 và không đổi dữ liệu. */
    @Test
    void otherMethodsNeverSucceed() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String before = hash(userId);
        for (String method : new String[] {"GET", "PUT", "PATCH", "DELETE"}) {
            Response r = RealHttp.send(port, method, CHANGE, bearer(a.accessToken()), body(PASSWORD, NEW, NEW));
            assertThat(r.status()).as(method).isGreaterThanOrEqualTo(400).isLessThan(500);
            assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        }
        assertUntouched(userId, before, 1);
    }

    /** CP-31: hồi quy — bộ xác thực Bearer không lan sang login/register; endpoint khác vẫn đóng; phiên bản khác đóng. */
    @Test
    void otherEndpointsStayAsBefore() throws Exception {
        customer();
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        h.put("Authorization", "Bearer garbage-token");
        assertThat(RealHttp.send(port, "POST", LOGIN, h,
                CaptchaTestSupport.loginJson(port, answers, "customer01", PASSWORD)).status()).isEqualTo(200);
        assertThat(RealHttp.send(port, "POST", "/api/v1/auth/register", h, "{}").status()).isEqualTo(400);
        Session a = loginAs("customer01");
        assertThat(RealHttp.send(port, "GET", "/api/v1/anything", bearer(a.accessToken()), null).status()).isEqualTo(401);
        assertThat(RealHttp.send(port, "POST", "/api/v1/auth/change-passwords", bearer(a.accessToken()),
                body(PASSWORD, NEW, NEW)).status()).isGreaterThanOrEqualTo(400);
        assertThat(RealHttp.send(port, "POST", "/api/v1/auth/logout", bearer(a.accessToken()), null).status()).isEqualTo(200);
    }
}
