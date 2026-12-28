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
 * Test tích hợp thật cho {@code POST /api/v1/auth/logout} (ticket 0032, ADR 0020): ứng dụng đầy đủ + Postgres 16 thật
 * (Testcontainers) + HTTP thật ({@link RealHttp}, luôn gửi {@code X-Client-Message-Id} hợp lệ). Không transactional, dọn dữ
 * liệu sau mỗi test. Hạn token dùng {@link MutableClock}, không {@code sleep}. Phủ TC-01..25 (log {@code userId} MDC được
 * dọn ở {@code LogoutMdcCleanupIntegrationTest}, cờ {@code Secure} ở {@code LogoutCookieSecureIntegrationTest}); TC-16 chỉ kiểm
 * phía DB vì API refresh chưa có.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(LogoutApiIntegrationTest.TestClockConfig.class)
class LogoutApiIntegrationTest {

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

    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String PASSWORD = "StrongPass123";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired RecordingCaptchaAnswerGenerator answers;
    @Autowired MutableClock clock;
    @Autowired JwtTokenService jwtTokens;
    @Value("${app.jwt.secret}") String jwtSecret;
    @LocalServerPort int port;
    @MockitoSpyBean RefreshTokenRepository refreshTokenRepository;
    @MockitoSpyBean SecurityEventRepository securityEventRepository;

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

    private Response logout(String accessToken) throws Exception {
        return RealHttp.send(port, "POST", LOGOUT, bearer(accessToken), null);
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

    private List<Map<String, Object>> logoutEvents(UUID userId) {
        return jdbc.queryForList("select * from identity.user_security_events where user_id = ? and event_type = 'LOGOUT'",
                userId);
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

    /** Khẳng định phản hồi 401 của logout: đúng mã, bao JSON thống nhất, thông điệp tiếng Việt, không cookie, không dữ liệu. */
    private static void assertUnauthorized(Response r, ErrorCode code) throws Exception {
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

    // ---------- thành công (TC-01..05, TC-18, TC-19) ----------

    /** TC-01, TC-18, TC-19: 3 lần đăng nhập = 3 family; logout thu hồi hết, cookie bị xóa, sự kiện LOGOUT đầy đủ. */
    @Test
    void logoutRevokesAllThreeSessionsClearsCookieAndRecordsEvent() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        loginAs("customer01");
        loginAs("customer01");
        assertThat(unrevoked(userId)).isEqualTo(3);

        Response r = logout(a.accessToken());

        assertThat(r.status()).isEqualTo(200);
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.path("data").path("revokedSessions").asInt()).isEqualTo(3);
        assertThat(j.path("data").path("message").asText()).isEqualTo("Đăng xuất thành công");
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        assertThat(r.body()).doesNotContain(a.accessToken()).doesNotContain(a.refreshToken()).doesNotContain("refresh");
        assertThat(unrevoked(userId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_tokens where revoked_at is not null",
                Integer.class)).isEqualTo(3);

        assertThat(r.headers().allValues("Set-Cookie")).hasSize(1);
        String cookie = r.header("Set-Cookie");
        assertThat(cookie).startsWith("refresh_token=;").contains("Path=/api/v1/auth").contains("HttpOnly")
                .contains("SameSite=Lax").contains("Max-Age=0").doesNotContain("Secure").doesNotContain("Domain");
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        assertThat(r.header("X-Client-Message-Id")).isNotBlank();

        List<Map<String, Object>> events = logoutEvents(userId);
        assertThat(events).hasSize(1);
        Map<String, Object> e = events.get(0);
        assertThat(e.get("actor_user_id")).isEqualTo(userId);
        assertThat(e.get("result")).isEqualTo("SUCCESS");
        assertThat(e.get("user_agent")).isEqualTo("JUnit-Agent/1.0");
        assertThat(e.get("ip_address")).isEqualTo("127.0.0.1");
        assertThat(e.get("created_at")).isNotNull();
        JsonNode meta = JSON.readTree(e.get("metadata").toString());
        assertThat(meta.path("scope").asText()).isEqualTo("ALL_DEVICES");
        assertThat(meta.path("revokedSessions").asInt()).isEqualTo(3);
        assertThat(meta.path("reason").asText()).isEqualTo("LOGOUT_ALL");
        assertThat(e.toString()).doesNotContain(a.accessToken()).doesNotContain(a.refreshToken());
    }

    /** TC-02: một phiên → revokedSessions=1. */
    @Test
    void singleSessionRevokedSessionsIsOne() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");

        assertThat(json(logout(a.accessToken())).path("data").path("revokedSessions").asInt()).isEqualTo(1);
        assertThat(unrevoked(userId)).isZero();
    }

    /** TC-03: không có phiên, hoặc chỉ token hết hạn/đã thu hồi → 200 với 0; vẫn ghi sự kiện LOGOUT. */
    @Test
    void noActiveSessionsIsStill200WithZeroAndEvent() throws Exception {
        UUID userId = customer();
        String access = jwtTokens.issue(userId, List.of("CUSTOMER"), List.of()).value();
        Response none = logout(access);
        assertThat(none.status()).isEqualTo(200);
        assertThat(json(none).path("data").path("revokedSessions").asInt()).isZero();
        assertThat(logoutEvents(userId)).hasSize(1);

        // Một token đã hết hạn (nới created_at lùi để thỏa ràng buộc) và một token đã thu hồi: đều không được đếm.
        jdbc.update("insert into identity.refresh_tokens (user_id, family_id, token_hash, expires_at, created_at) "
                + "values (?, gen_random_uuid(), repeat('a', 64), now() - interval '1 hour', now() - interval '2 hours')", userId);
        jdbc.update("insert into identity.refresh_tokens (user_id, family_id, token_hash, expires_at, revoked_at) "
                + "values (?, gen_random_uuid(), repeat('b', 64), now() + interval '1 day', now())", userId);
        Response again = logout(access);
        assertThat(json(again).path("data").path("revokedSessions").asInt()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_tokens where revoked_at is null",
                Integer.class)).isEqualTo(1); // token hết hạn không bị chạm
        assertThat(logoutEvents(userId)).hasSize(2);
    }

    /** TC-04: gọi lần hai và ba vẫn 200 và 0; mỗi lần ghi một sự kiện. */
    @Test
    void repeatedLogoutIsIdempotent() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        loginAs("customer01");

        assertThat(json(logout(a.accessToken())).path("data").path("revokedSessions").asInt()).isEqualTo(2);
        for (int i = 0; i < 2; i++) {
            Response r = logout(a.accessToken());
            assertThat(r.status()).isEqualTo(200);
            assertThat(json(r).path("data").path("revokedSessions").asInt()).isZero();
            assertThat(r.header("Set-Cookie")).startsWith("refresh_token=;");
        }
        assertThat(logoutEvents(userId)).hasSize(3);
    }

    /** TC-05: cookie vắng, rác, hoặc của user khác đều không ảnh hưởng; chỉ {@code sub} của JWT quyết định. */
    @Test
    void refreshCookieIsOptionalAndNeverUsedForIdentity() throws Exception {
        UUID alice = createUser("alice01", "ACTIVE", "CUSTOMER");
        UUID bob = createUser("bob01", "ACTIVE", "CUSTOMER");
        Session a = loginAs("alice01");
        Session b = loginAs("bob01");

        Map<String, String> withBobCookie = bearer(a.accessToken());
        withBobCookie.put("Cookie", "refresh_token=" + b.refreshToken());
        Response r = RealHttp.send(port, "POST", LOGOUT, withBobCookie, null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isEqualTo(1);
        assertThat(unrevoked(alice)).isZero();
        assertThat(unrevoked(bob)).isEqualTo(1);

        Map<String, String> garbage = bearer(a.accessToken());
        garbage.put("Cookie", "refresh_token=%%%not-a-token%%%; other=1");
        assertThat(RealHttp.send(port, "POST", LOGOUT, garbage, null).status()).isEqualTo(200);
        assertThat(logout(a.accessToken()).status()).isEqualTo(200); // không cookie
        assertThat(unrevoked(bob)).isEqualTo(1);
    }

    /** TC-22: thân JSON (hợp lệ hay sai) và Content-Type lạ bị bỏ qua; không lỗi. */
    @Test
    void requestBodyIsIgnored() throws Exception {
        customer();
        Session a = loginAs("customer01");
        Map<String, String> h = bearer(a.accessToken());
        h.put("Content-Type", "application/json");
        assertThat(RealHttp.send(port, "POST", LOGOUT, h, "{\"userId\":\"" + UUID.randomUUID() + "\"}").status()).isEqualTo(200);
        assertThat(RealHttp.send(port, "POST", LOGOUT, h, "{not json").status()).isEqualTo(200);
        h.put("Content-Type", "text/plain");
        assertThat(RealHttp.send(port, "POST", LOGOUT, h, "hello").status()).isEqualTo(200);
    }

    // ---------- 401 (TC-06..10, TC-25) ----------

    /** TC-06: thiếu Authorization, sai lược đồ, Bearer rỗng → 401 MISSING_ACCESS_TOKEN. */
    @Test
    void missingOrNonBearerAuthorizationIs401Missing() throws Exception {
        assertUnauthorized(RealHttp.send(port, "POST", LOGOUT, Map.of(), null), ErrorCode.MISSING_ACCESS_TOKEN);
        for (String header : new String[] {"Basic dXNlcjpwYXNz", "Bearer", "Bearer ", "Bearer    ", "Token abc", ""}) {
            assertUnauthorized(RealHttp.send(port, "POST", LOGOUT, Map.of("Authorization", header), null),
                    ErrorCode.MISSING_ACCESS_TOKEN);
        }
        assertThat(count("user_security_events")).isZero();
    }

    /** TC-07: hết hạn (đồng hồ tua) → ACCESS_TOKEN_EXPIRED; token của user vẫn nguyên. */
    @Test
    void expiredTokenIs401Expired() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        assertUnauthorized(logout(a.accessToken()), ErrorCode.ACCESS_TOKEN_EXPIRED);
        assertThat(unrevoked(userId)).isEqualTo(1);
        assertThat(logoutEvents(userId)).isEmpty();
    }

    /** TC-08: sai chữ ký, sửa payload, alg=none, chuỗi rác → INVALID_ACCESS_TOKEN. */
    @Test
    void tamperedAndGarbageTokensAre401Invalid() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        String[] parts = a.accessToken().split("\\.");
        String forged = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"" + UUID.randomUUID() + "\",\"iss\":\"shopsphere\",\"aud\":\"shopsphere-api\",\"exp\":"
                        + Instant.now().plusSeconds(600).getEpochSecond() + ",\"roles\":[],\"perms\":[]}")
                        .getBytes(StandardCharsets.UTF_8));
        String none = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        for (String bad : new String[] {
                jwt("another-secret-0123456789-abcdefghijklmnopqrstu", claims(userId)),
                parts[0] + "." + forged + "." + parts[2],
                none + "." + parts[1] + ".",
                a.accessToken().substring(0, a.accessToken().length() - 4) + "AAAA",
                "garbage", "a.b.c", "....", "eyJhbGciOiJIUzI1NiJ9.e30.x"}) {
            assertUnauthorized(logout(bad), ErrorCode.INVALID_ACCESS_TOKEN);
        }
        assertThat(unrevoked(userId)).isEqualTo(1);
    }

    /** TC-09: sai iss, sai aud, thiếu sub, thiếu exp, sub không phải UUID → INVALID_ACCESS_TOKEN. */
    @Test
    void wrongIssuerAudienceOrBrokenClaimsAre401Invalid() throws Exception {
        UUID userId = customer();
        loginAs("customer01");
        List<String> tokens = new ArrayList<>();
        tokens.add(jwt(jwtSecret, claims(userId).issuer("evil")));
        tokens.add(jwt(jwtSecret, claims(userId).audience(List.of("other-api"))));
        tokens.add(jwt(jwtSecret, JwtClaimsSet.builder().issuer("shopsphere").audience(List.of("shopsphere-api"))
                .expiresAt(Instant.now().plusSeconds(600)).claim("roles", List.of()).claim("perms", List.of())));
        tokens.add(jwt(jwtSecret, JwtClaimsSet.builder().subject(userId.toString()).issuer("shopsphere")
                .audience(List.of("shopsphere-api")).claim("roles", List.of()).claim("perms", List.of())));
        tokens.add(jwt(jwtSecret, claims(userId).subject("not-a-uuid")));
        for (String t : tokens) {
            assertUnauthorized(logout(t), ErrorCode.INVALID_ACCESS_TOKEN);
        }
        assertThat(unrevoked(userId)).isEqualTo(1);
    }

    /** TC-10: refresh token (chuỗi đục) hoặc JWT không phải access token trong Bearer → UNSUPPORTED_TOKEN_TYPE. */
    @Test
    void refreshTokenInBearerIs401UnsupportedType() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");

        assertUnauthorized(logout(a.refreshToken()), ErrorCode.UNSUPPORTED_TOKEN_TYPE);
        String notAccess = jwt(jwtSecret, JwtClaimsSet.builder().subject(userId.toString()).issuer("shopsphere")
                .audience(List.of("shopsphere-api")).expiresAt(Instant.now().plusSeconds(600)));
        assertUnauthorized(logout(notAccess), ErrorCode.UNSUPPORTED_TOKEN_TYPE);
        assertThat(unrevoked(userId)).isEqualTo(1);
    }

    /** Token hợp lệ của user không tồn tại: logout vẫn 200 với 0 (không tra trạng thái user, ADR 0020 điểm 2). */
    @Test
    void validTokenForUnknownUserIs200WithZero() throws Exception {
        UUID ghost = UUID.randomUUID();
        Response r = logout(jwtTokens.issue(ghost, List.of(), List.of()).value());
        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isZero();
    }

    // ---------- trạng thái user (TC-11..13) ----------

    /** TC-11: DISABLED và LOCKED với JWT hợp lệ → 200 và thu hồi hết. */
    @Test
    void disabledAndLockedUsersCanLogout() throws Exception {
        UUID disabled = createUser("disabled01", "ACTIVE", "CUSTOMER");
        UUID locked = createUser("locked01", "ACTIVE", "CUSTOMER");
        Session d = loginAs("disabled01");
        Session l = loginAs("locked01");
        jdbc.update("update identity.users set status = 'DISABLED' where id = ?", disabled);
        jdbc.update("update identity.users set status = 'LOCKED', locked_until = now() + interval '1 hour', "
                + "failed_login_attempts = 5 where id = ?", locked);

        assertThat(json(logout(d.accessToken())).path("data").path("revokedSessions").asInt()).isEqualTo(1);
        assertThat(json(logout(l.accessToken())).path("data").path("revokedSessions").asInt()).isEqualTo(1);
        assertThat(unrevoked(disabled)).isZero();
        assertThat(unrevoked(locked)).isZero();
        assertThat(logoutEvents(disabled)).hasSize(1);
    }

    /** TC-12: user đã xóa mềm vẫn đăng xuất được. */
    @Test
    void softDeletedUserCanLogout() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        jdbc.update("update identity.users set deleted_at = now() where id = ?", userId);

        Response r = logout(a.accessToken());
        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isEqualTo(1);
        assertThat(unrevoked(userId)).isZero();
    }

    /** TC-13: user không có vai trò nào vẫn đăng xuất được. */
    @Test
    void userWithoutRolesCanLogout() throws Exception {
        UUID userId = createUser("norole01", "ACTIVE");
        Session a = loginAs("norole01");

        assertThat(json(logout(a.accessToken())).path("data").path("revokedSessions").asInt()).isEqualTo(1);
        assertThat(unrevoked(userId)).isZero();
    }

    // ---------- giao dịch (TC-14, TC-15) ----------

    /** TC-14: lỗi khi thu hồi → 500, không sự kiện, token còn nguyên; lỗi hạ tầng tạm thời → 503. */
    @Test
    void revokeFailureRollsBackAndReturns500Or503() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        loginAs("customer01");

        doThrow(new IllegalStateException("boom: secret detail")).when(refreshTokenRepository)
                .revokeActiveReturningFamilies(any(), any());
        Response r = logout(a.accessToken());
        assertThat(r.status()).isEqualTo(500);
        assertThat(json(r).path("error").path("code").asText()).isEqualTo("INTERNAL_SERVER_ERROR");
        assertThat(r.body()).doesNotContain("boom").doesNotContain("secret");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertThat(unrevoked(userId)).isEqualTo(2);
        assertThat(logoutEvents(userId)).isEmpty();

        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host")).when(refreshTokenRepository)
                .revokeActiveReturningFamilies(any(), any());
        Response unavailable = logout(a.accessToken());
        assertThat(unavailable.status()).isEqualTo(503);
        assertThat(json(unavailable).path("error").path("code").asText()).isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(unavailable.body()).doesNotContain("secret-host");
        assertThat(logs.allText()).doesNotContain("secret-host");
        assertThat(unrevoked(userId)).isEqualTo(2);
    }

    /** TC-15: lỗi khi ghi sự kiện LOGOUT → rollback cả việc thu hồi (không thu hồi dở), 500, không cookie xóa. */
    @Test
    void eventInsertFailureRollsBackRevocation() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        loginAs("customer01");
        loginAs("customer01");
        doThrow(new IllegalStateException("insert failed")).when(securityEventRepository)
                .save(argThat((SecurityEvent e) -> e != null && e.getEventType() == SecurityEventType.LOGOUT));

        Response r = logout(a.accessToken());

        assertThat(r.status()).isEqualTo(500);
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertThat(unrevoked(userId)).isEqualTo(3);
        assertThat(logoutEvents(userId)).isEmpty();
    }

    // ---------- DB (TC-16), đồng thời (TC-17) ----------

    /** TC-16 (phía DB): sau logout mọi refresh token cũ có {@code revoked_at}; API refresh chưa có nên chưa thử qua HTTP. */
    @Test
    void oldRefreshTokensAreRevokedInDatabaseAfterLogout() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        Session b = loginAs("customer01");

        logout(a.accessToken());

        for (Session s : List.of(a, b)) {
            Timestamp revokedAt = jdbc.queryForObject("select revoked_at from identity.refresh_tokens where token_hash = ?",
                    Timestamp.class, sha256Hex(s.refreshToken()));
            assertThat(revokedAt).isNotNull();
        }
        assertThat(unrevoked(userId)).isZero();
    }

    /** TC-17: hai logout đồng thời của cùng user (3 family) → cả hai 200, tổng revokedSessions đúng 3, đúng 2 sự kiện. */
    @Test
    void concurrentLogoutsRevokeEachFamilyExactlyOnce() throws Exception {
        UUID userId = customer();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 8; round++) {
                jdbc.update("delete from identity.user_security_events");
                Session a = loginAs("customer01");
                loginAs("customer01");
                loginAs("customer01");
                CountDownLatch start = new CountDownLatch(1);
                List<Callable<Response>> calls = List.of(
                        () -> {
                            start.await();
                            return logout(a.accessToken());
                        },
                        () -> {
                            start.await();
                            return logout(a.accessToken());
                        });
                List<Future<Response>> futures = new ArrayList<>();
                for (Callable<Response> c : calls) {
                    futures.add(pool.submit(c));
                }
                start.countDown();
                int total = 0;
                for (Future<Response> f : futures) {
                    Response r = f.get(30, TimeUnit.SECONDS);
                    assertThat(r.status()).isEqualTo(200);
                    total += json(r).path("data").path("revokedSessions").asInt();
                }
                assertThat(total).as("vòng %d", round).isEqualTo(3);
                assertThat(unrevoked(userId)).isZero();
                assertThat(logoutEvents(userId)).hasSize(2);
                jdbc.update("delete from identity.refresh_tokens");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------- tương quan, phương thức, hồi quy (TC-20..25) ----------

    /** TC-21: thiếu hoặc sai X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID, trước cả 401 và trước khi xử lý. */
    @Test
    void missingOrBadClientMessageIdIs400BeforeAuth() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");

        Response noId = RealHttp.sendExact(port, "POST", LOGOUT, bearer(a.accessToken()), null);
        assertThat(noId.status()).isEqualTo(400);
        assertThat(json(noId).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        Map<String, String> bad = bearer(a.accessToken());
        bad.put("X-Client-Message-Id", "nope");
        assertThat(RealHttp.sendExact(port, "POST", LOGOUT, bad, null).status()).isEqualTo(400);
        Response noIdNoAuth = RealHttp.sendExact(port, "POST", LOGOUT, Map.of(), null);
        assertThat(noIdNoAuth.status()).isEqualTo(400);
        assertThat(unrevoked(userId)).isEqualTo(1);
        assertThat(logoutEvents(userId)).isEmpty();
    }

    /** TC-23: phương thức khác tới /auth/logout không bao giờ là 200 và không đổi dữ liệu. */
    @Test
    void otherMethodsNeverSucceedAndChangeNothing() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        for (String method : new String[] {"GET", "PUT", "PATCH", "DELETE"}) {
            Response r = RealHttp.send(port, method, LOGOUT, bearer(a.accessToken()), null);
            assertThat(r.status()).as(method).isGreaterThanOrEqualTo(400).isLessThan(500);
            assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        }
        assertThat(unrevoked(userId)).isEqualTo(1);
        assertThat(logoutEvents(userId)).isEmpty();
    }

    /** TC-24: hồi quy — bộ xác thực Bearer chỉ áp cho logout: login/register vẫn công khai kể cả khi gửi Authorization rác. */
    @Test
    void bearerAuthenticationOnlyAppliesToLogout() throws Exception {
        customer();
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        h.put("Authorization", "Bearer garbage-token");
        Response login = RealHttp.send(port, "POST", LOGIN, h,
                CaptchaTestSupport.loginJson(port, answers, "customer01", PASSWORD));
        assertThat(login.status()).isEqualTo(200);

        Response register = RealHttp.send(port, "POST", "/api/v1/auth/register", h, "{}");
        assertThat(register.status()).isEqualTo(400); // tới được controller (validation), không bị 401

        // Endpoint khác vẫn từ chối kể cả khi mang access token hợp lệ (chưa có xác thực cho API khác: lát 4).
        Session a = loginAs("customer01");
        Response other = RealHttp.send(port, "GET", "/api/v1/anything", bearer(a.accessToken()), null);
        assertThat(other.status()).isEqualTo(401);
        assertThat(json(other).path("error").path("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(RealHttp.send(port, "GET", "/api/v1/anything", Map.of(), null).status()).isEqualTo(401);
    }

    /** CORS: preflight từ origin đã cấu hình cho phép Authorization và credentials. */
    @Test
    void corsPreflightAllowsAuthorizationAndCredentials() throws Exception {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Origin", "http://localhost:3000");
        h.put("Access-Control-Request-Method", "POST");
        h.put("Access-Control-Request-Headers", "authorization,x-client-message-id");
        Response r = RealHttp.send(port, "OPTIONS", LOGOUT, h, null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Access-Control-Allow-Origin")).isEqualTo("http://localhost:3000");
        assertThat(r.header("Access-Control-Allow-Credentials")).isEqualTo("true");
        assertThat(r.header("Access-Control-Allow-Headers").toLowerCase()).contains("authorization");
    }

    /** TC-20: log của một lượt đăng xuất không chứa Authorization, access token, refresh token hay giá trị cookie. */
    @Test
    void logsNeverContainTokensOrCookies() throws Exception {
        UUID userId = customer();
        Session a = loginAs("customer01");
        Map<String, String> h = bearer(a.accessToken());
        h.put("Cookie", "refresh_token=" + a.refreshToken());
        assertThat(RealHttp.send(port, "POST", LOGOUT, h, null).status()).isEqualTo(200);
        // và cả các lượt thất bại
        logout(a.refreshToken());
        logout(a.accessToken().substring(0, 20) + "x.y.z");

        String text = logs.allText();
        assertThat(text).doesNotContain(a.accessToken()).doesNotContain(a.refreshToken())
                .doesNotContain(a.accessToken().split("\\.")[1]).doesNotContainIgnoringCase("Bearer ")
                .doesNotContain("Authorization");
        assertThat(logs.entries()).anySatisfy(e -> {
            assertThat(e.message()).contains("Đăng xuất mọi thiết bị").contains("revokedSessions=1");
            assertThat(e.context()).containsEntry("userId", userId.toString());
        });
    }
}
