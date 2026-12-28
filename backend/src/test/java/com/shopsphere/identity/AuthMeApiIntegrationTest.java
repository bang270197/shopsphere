package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.CaptchaTestSupport;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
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
 * Test tích hợp thật cho {@code GET /api/v1/auth/me} (ticket 0033, ADR 0021): ứng dụng đầy đủ + Postgres 16 thật + HTTP
 * thật ({@link RealHttp}, luôn gửi {@code X-Client-Message-Id} hợp lệ trừ khi dùng {@code sendExact}). Hạn token dùng
 * {@link MutableClock}. Phủ ME-01..25; ME-26 (MDC được dọn) ở {@code MeMdcCleanupIntegrationTest}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(AuthMeApiIntegrationTest.TestClockConfig.class)
class AuthMeApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Thay đồng hồ ứng dụng bằng {@link MutableClock}. */
    @TestConfiguration
    static class TestClockConfig {

        /** Đồng hồ có thể tua, được ưu tiên hơn đồng hồ hệ thống. */
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    private static final String ME = "/api/v1/auth/me";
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
    @MockitoSpyBean UserRepository userRepository;

    private LogCapture logs;

    /** Dọn dữ liệu, trả đồng hồ về giờ thật và bắt log. */
    @BeforeEach
    void setUp() {
        wipe();
        clock.useSystemTime();
        logs = new LogCapture();
    }

    /** Gỡ bộ bắt log, gỡ spy, trả đồng hồ và dọn dữ liệu. */
    @AfterEach
    void tearDown() {
        logs.close();
        reset(userRepository);
        clock.useSystemTime();
        wipe();
    }

    private void wipe() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
    }

    // ---------- helpers ----------

    private UUID createUser(String username, String status, String... roleCodes) {
        jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone, status, "
                + "password_changed_at) values (?, ?, ?, 'Nguyễn Văn A', '0912345678', ?, now())",
                username, username + "@example.com", encoder.encode(PASSWORD), status);
        UUID id = jdbc.queryForObject("select id from identity.users where username = ?", UUID.class, username);
        for (String role : roleCodes) {
            assign(id, role);
        }
        return id;
    }

    private void assign(UUID userId, String role) {
        jdbc.update("insert into identity.user_roles (user_id, role_id) "
                + "select ?, id from identity.roles where code = ? and deleted_at is null", userId, role);
    }

    private UUID customer() {
        return createUser("customer01", "ACTIVE", "CUSTOMER");
    }

    private String tokenFor(UUID id) {
        return jwtTokens.issue(id, List.of("CUSTOMER"), List.of()).value();
    }

    private String loginAccess(String username) throws Exception {
        Response r = RealHttp.send(port, "POST", LOGIN, Map.of("Content-Type", "application/json"),
                CaptchaTestSupport.loginJson(port, answers, username, PASSWORD));
        assertThat(r.status()).isEqualTo(200);
        return JSON.readTree(r.body()).path("data").path("accessToken").asText();
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return h;
    }

    private Response me(String token) throws Exception {
        return RealHttp.send(port, "GET", ME, bearer(token), null);
    }

    private static JsonNode json(Response r) throws Exception {
        return JSON.readTree(r.body());
    }

    private String jwt(String secret, JwtClaimsSet.Builder claims) {
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();
    }

    private JwtClaimsSet.Builder claims(UUID userId) {
        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        return JwtClaimsSet.builder().subject(userId.toString()).issuer("shopsphere").audience(List.of("shopsphere-api"))
                .issuedAt(now).expiresAt(now.plus(Duration.ofMinutes(15))).id(UUID.randomUUID().toString())
                .claim("roles", List.of("CUSTOMER")).claim("perms", List.of());
    }

    private static void assertError(Response r, int status, ErrorCode code) throws Exception {
        assertThat(r.status()).isEqualTo(status);
        assertThat(r.header("Content-Type")).startsWith("application/json");
        assertThat(r.header("Cache-Control")).contains("no-store");
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isFalse();
        assertThat(j.has("data")).isFalse();
        assertThat(j.path("error").path("code").asText()).isEqualTo(code.getCode());
        assertThat(j.path("error").path("message").asText()).isEqualTo(code.getMessage());
        assertThat(j.path("error").path("details").isObject()).isTrue();
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertThat(r.body()).doesNotContain("Bearer").doesNotContain("Exception").doesNotContain("at com.");
    }

    // ---------- 200 (ME-01, 12..20) ----------

    /** ME-01, ME-18, ME-19: user ACTIVE sau login thật; đủ trường, lastLoginAt khớp DB, không trường nhạy cảm. */
    @Test
    void activeUserGets200WithContractFields() throws Exception {
        UUID id = customer();
        String access = loginAccess("customer01");

        Response r = me(access);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        JsonNode d = j.path("data");
        assertThat(d.path("id").asText()).isEqualTo(id.toString());
        assertThat(d.path("username").asText()).isEqualTo("customer01");
        assertThat(d.path("email").asText()).isEqualTo("customer01@example.com");
        assertThat(d.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(d.path("roles")).hasSize(1);
        assertThat(d.path("roles").get(0).asText()).isEqualTo("CUSTOMER");
        Instant created = jdbc.queryForObject("select created_at from identity.users where id = ?", Timestamp.class, id)
                .toInstant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS); // JSON giữ độ chính xác mili giây
        Instant lastLogin = jdbc.queryForObject("select last_login_at from identity.users where id = ?",
                Timestamp.class, id).toInstant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        assertThat(Instant.parse(d.path("createdAt").asText())).isEqualTo(created);
        assertThat(d.path("lastLoginAt").isNull()).isFalse();
        assertThat(Instant.parse(d.path("lastLoginAt").asText())).isEqualTo(lastLogin);
        // ME-19: đúng bảy trường, không trường nhạy cảm, không token.
        List<String> names = new ArrayList<>();
        d.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("id", "username", "email", "status", "roles", "createdAt",
                "lastLoginAt");
        assertThat(r.body()).doesNotContain("password").doesNotContain("failed_login").doesNotContain("failedLogin")
                .doesNotContain("locked").doesNotContain("deleted").doesNotContain("version")
                .doesNotContain("permissions").doesNotContain("accessToken").doesNotContain("refreshToken")
                .doesNotContain(access).doesNotContain("$2");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
    }

    /**
     * ME-12: user bị khóa do đăng nhập sai (khóa qua API login thật: status LOCKED + locked_until) còn access token
     * hợp lệ → 403 ACCOUNT_NOT_ACTIVE như mọi user LOCKED; không đổi gì trong DB (ADR 0021 mục Điều chỉnh).
     */
    @Test
    void userLockedByRealLoginFailuresGets403() throws Exception {
        UUID id = customer();
        String access = loginAccess("customer01");
        for (int i = 0; i < maxFailedAttempts; i++) {
            Response bad = RealHttp.send(port, "POST", LOGIN, Map.of("Content-Type", "application/json"),
                    CaptchaTestSupport.loginJson(port, answers, "customer01", "WrongPassword9"));
            assertThat(bad.status()).isEqualTo(401);
        }
        Map<String, Object> before = jdbc.queryForMap("select status, failed_login_attempts, locked_until "
                + "from identity.users where id = ?", id);
        assertThat(before.get("status")).isEqualTo("LOCKED");
        assertThat(before.get("locked_until")).isNotNull();

        assertError(me(access), 403, ErrorCode.ACCOUNT_NOT_ACTIVE);

        assertThat(jdbc.queryForMap("select status, failed_login_attempts, locked_until from identity.users "
                + "where id = ?", id)).isEqualTo(before);
    }

    /** ME-13: gán thêm vai trò rồi gọi lại bằng cùng JWT cũ → vai trò mới; claim roles giả của JWT bị bỏ qua. */
    @Test
    void rolesComeFromDatabaseNotFromJwt() throws Exception {
        UUID id = customer();
        String old = tokenFor(id);
        assertThat(json(me(old)).path("data").path("roles").toString()).isEqualTo("[\"CUSTOMER\"]");

        assign(id, "STAFF");
        assertThat(json(me(old)).path("data").path("roles").toString()).isEqualTo("[\"CUSTOMER\",\"STAFF\"]");

        String forged = jwt(jwtSecret, claims(id).claim("roles", List.of("ADMIN", "SUPERUSER")));
        assertThat(json(me(forged)).path("data").path("roles").toString()).isEqualTo("[\"CUSTOMER\",\"STAFF\"]");
    }

    /** ME-14: mapping thu hồi và vai trò xóa mềm không xuất hiện. */
    @Test
    void revokedMappingAndDeletedRoleAreNotListed() throws Exception {
        UUID id = createUser("multi01", "ACTIVE", "CUSTOMER", "STAFF", "ADMIN");
        jdbc.update("update identity.user_roles set deleted_at = now() where user_id = ? and role_id = "
                + "(select id from identity.roles where code = 'ADMIN')", id);
        assertThat(json(me(tokenFor(id))).path("data").path("roles").toString()).isEqualTo("[\"CUSTOMER\",\"STAFF\"]");

        jdbc.update("update identity.roles set deleted_at = now() where code = 'STAFF'");
        try {
            assertThat(json(me(tokenFor(id))).path("data").path("roles").toString()).isEqualTo("[\"CUSTOMER\"]");
        } finally {
            jdbc.update("update identity.roles set deleted_at = null where code = 'STAFF'");
        }
    }

    /** ME-15, ME-16, ME-17: không vai trò → []; nhiều vai trò sắp theo code; chưa đăng nhập → lastLoginAt null. */
    @Test
    void emptyRolesSortedRolesAndNullLastLogin() throws Exception {
        UUID none = createUser("norole01", "ACTIVE");
        JsonNode d = json(me(tokenFor(none))).path("data");
        assertThat(d.path("roles").isArray()).isTrue();
        assertThat(d.path("roles")).isEmpty();
        assertThat(d.has("lastLoginAt")).isTrue();
        assertThat(d.path("lastLoginAt").isNull()).isTrue();

        UUID many = createUser("many01", "ACTIVE", "STAFF", "CUSTOMER", "ADMIN");
        assertThat(json(me(tokenFor(many))).path("data").path("roles").toString())
                .isEqualTo("[\"ADMIN\",\"CUSTOMER\",\"STAFF\"]");
    }

    /** ME-20: userId trong query/header/body bị bỏ qua; luôn trả user của sub. */
    @Test
    void clientSuppliedUserIdIsIgnored() throws Exception {
        UUID alice = createUser("alice01", "ACTIVE", "CUSTOMER");
        UUID bob = createUser("bob01", "ACTIVE", "STAFF");
        Map<String, String> h = bearer(tokenFor(alice));
        h.put("X-User-Id", bob.toString());
        h.put("Content-Type", "application/json");

        Response r = RealHttp.send(port, "GET", ME + "?userId=" + bob + "&id=" + bob, h,
                "{\"userId\":\"" + bob + "\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("id").asText()).isEqualTo(alice.toString());
        assertThat(json(r).path("data").path("username").asText()).isEqualTo("alice01");
    }

    // ---------- 401 token (ME-02..07) ----------

    /** ME-02. */
    @Test
    void missingOrNonBearerIs401Missing() throws Exception {
        assertError(RealHttp.send(port, "GET", ME, Map.of(), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        for (String h : new String[] {"Basic dXNlcjpwYXNz", "Bearer", "Bearer ", "Token abc", ""}) {
            assertError(RealHttp.send(port, "GET", ME, Map.of("Authorization", h), null), 401,
                    ErrorCode.MISSING_ACCESS_TOKEN);
        }
    }

    /** ME-03. */
    @Test
    void tamperedAndGarbageTokensAre401Invalid() throws Exception {
        UUID id = customer();
        String good = tokenFor(id);
        String[] parts = good.split("\\.");
        String forged = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"" + UUID.randomUUID() + "\",\"iss\":\"shopsphere\",\"aud\":\"shopsphere-api\",\"exp\":"
                        + Instant.now().plusSeconds(600).getEpochSecond() + "}").getBytes(StandardCharsets.UTF_8));
        String none = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        for (String bad : new String[] {jwt("another-secret-0123456789-abcdefghijklmnopqrstu", claims(id)),
                parts[0] + "." + forged + "." + parts[2], none + "." + parts[1] + ".",
                good.substring(0, good.length() - 4) + "AAAA", "garbage", "a.b.c", "...."}) {
            assertError(me(bad), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        }
    }

    /** ME-04: hết hạn theo đồng hồ cố định. */
    @Test
    void expiredTokenIs401Expired() throws Exception {
        UUID id = customer();
        String token = tokenFor(id);
        assertThat(me(token).status()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        assertError(me(token), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);
    }

    /** ME-05, ME-06. */
    @Test
    void wrongIssuerAudienceOrBrokenSubAre401Invalid() throws Exception {
        UUID id = customer();
        List<String> tokens = List.of(jwt(jwtSecret, claims(id).issuer("evil")),
                jwt(jwtSecret, claims(id).audience(List.of("other-api"))),
                jwt(jwtSecret, JwtClaimsSet.builder().issuer("shopsphere").audience(List.of("shopsphere-api"))
                        .expiresAt(Instant.now().plusSeconds(600)).claim("roles", List.of()).claim("perms", List.of())),
                jwt(jwtSecret, claims(id).subject("not-a-uuid")));
        for (String t : tokens) {
            assertError(me(t), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        }
    }

    /** ME-07: refresh token đục hoặc JWT không phải access token. */
    @Test
    void nonAccessTokensAre401UnsupportedType() throws Exception {
        UUID id = customer();
        Response login = RealHttp.send(port, "POST", LOGIN, Map.of("Content-Type", "application/json"),
                CaptchaTestSupport.loginJson(port, answers, "customer01", PASSWORD));
        String cookie = login.header("Set-Cookie");
        String refresh = cookie.substring("refresh_token=".length(), cookie.indexOf(';'));
        assertError(me(refresh), 401, ErrorCode.UNSUPPORTED_TOKEN_TYPE);
        String notAccess = jwt(jwtSecret, JwtClaimsSet.builder().subject(id.toString()).issuer("shopsphere")
                .audience(List.of("shopsphere-api")).expiresAt(Instant.now().plusSeconds(600)));
        assertError(me(notAccess), 401, ErrorCode.UNSUPPORTED_TOKEN_TYPE);
    }

    // ---------- trạng thái user (ME-08..11) ----------

    /** ME-08: JWT hợp lệ nhưng user không tồn tại → 401, không phải 404. */
    @Test
    void unknownUserIs401InvalidNot404() throws Exception {
        assertError(me(tokenFor(UUID.randomUUID())), 401, ErrorCode.INVALID_ACCESS_TOKEN);
    }

    /** ME-09, ME-10. */
    @Test
    void lockedAndDisabledUsersAre403() throws Exception {
        UUID locked = createUser("locked01", "LOCKED", "CUSTOMER");
        UUID disabled = createUser("disabled01", "DISABLED", "CUSTOMER");
        assertError(me(tokenFor(locked)), 403, ErrorCode.ACCOUNT_NOT_ACTIVE);
        assertError(me(tokenFor(disabled)), 403, ErrorCode.ACCOUNT_NOT_ACTIVE);
    }

    /** ME-11: xóa mềm, mọi status → 403. */
    @Test
    void softDeletedUserIs403ForAnyStatus() throws Exception {
        for (String status : new String[] {"ACTIVE", "LOCKED", "DISABLED"}) {
            UUID id = createUser("gone_" + status.toLowerCase(), status, "CUSTOMER");
            jdbc.update("update identity.users set deleted_at = now() where id = ?", id);
            assertError(me(tokenFor(id)), 403, ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
    }

    // ---------- lỗi hạ tầng (ME-21), tương quan (ME-22), phương thức (ME-24), hồi quy (ME-25) ----------

    /** ME-21: lỗi hạ tầng tạm thời → 503, lỗi khác → 500; không lộ chi tiết. */
    @Test
    void databaseFailuresAre503Or500WithoutDetails() throws Exception {
        UUID id = customer();
        String token = tokenFor(id);

        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host")).when(userRepository)
                .findByIdIncludingDeleted(any());
        Response unavailable = me(token);
        assertError(unavailable, 503, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(unavailable.body()).doesNotContain("secret-host");
        assertThat(logs.allText()).doesNotContain("secret-host");

        doThrow(new IllegalStateException("boom: secret detail")).when(userRepository).findByIdIncludingDeleted(any());
        Response failed = me(token);
        assertError(failed, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(failed.body()).doesNotContain("boom").doesNotContain("secret");

        reset(userRepository);
        assertThat(me(token).status()).isEqualTo(200);
    }

    /** ME-22: thiếu/sai X-Client-Message-Id → 400 trước cả 401. */
    @Test
    void missingOrBadClientMessageIdIs400BeforeAuth() throws Exception {
        UUID id = customer();
        Response noId = RealHttp.sendExact(port, "GET", ME, bearer(tokenFor(id)), null);
        assertThat(noId.status()).isEqualTo(400);
        assertThat(json(noId).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        Map<String, String> bad = bearer(tokenFor(id));
        bad.put("X-Client-Message-Id", "nope");
        assertThat(RealHttp.sendExact(port, "GET", ME, bad, null).status()).isEqualTo(400);
        Response noIdNoAuth = RealHttp.sendExact(port, "GET", ME, Map.of(), null);
        assertThat(noIdNoAuth.status()).isEqualTo(400);
        assertThat(json(noIdNoAuth).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
    }

    /** ME-24: phương thức khác tới /auth/me không bao giờ 200 và không đổi dữ liệu. */
    @Test
    void otherMethodsNeverSucceed() throws Exception {
        UUID id = customer();
        int before = jdbc.queryForObject("select count(*) from identity.users", Integer.class);
        for (String method : new String[] {"POST", "PUT", "PATCH", "DELETE"}) {
            Response r = RealHttp.send(port, method, ME, bearer(tokenFor(id)), null);
            assertThat(r.status()).as(method).isGreaterThanOrEqualTo(400).isLessThan(500);
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isEqualTo(before);
    }

    /** ME-25: hồi quy — login/register vẫn công khai kể cả khi gửi Authorization rác; endpoint khác vẫn từ chối. */
    @Test
    void otherEndpointsStayUnchanged() throws Exception {
        customer();
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        h.put("Authorization", "Bearer garbage-token");
        assertThat(RealHttp.send(port, "POST", LOGIN, h,
                CaptchaTestSupport.loginJson(port, answers, "customer01", PASSWORD)).status()).isEqualTo(200);
        assertThat(RealHttp.send(port, "POST", "/api/v1/auth/register", h, "{}").status()).isEqualTo(400);

        String access = loginAccess("customer01");
        Response other = RealHttp.send(port, "GET", "/api/v1/anything", bearer(access), null);
        assertThat(other.status()).isEqualTo(401);
        assertThat(json(other).path("error").path("code").asText()).isEqualTo("UNAUTHORIZED");
        // /me không mở thêm đường dẫn con.
        assertThat(RealHttp.send(port, "GET", ME + "/x", bearer(access), null).status()).isGreaterThanOrEqualTo(400);
        // logout vẫn hoạt động với token hợp lệ.
        assertThat(RealHttp.send(port, "POST", "/api/v1/auth/logout", bearer(access), null).status()).isEqualTo(200);
    }

    /** ME-26 (phần log): log không chứa Authorization, token hay email; có userId trong MDC. */
    @Test
    void logsNeverContainTokensOrEmailButCarryUserId() throws Exception {
        UUID id = customer();
        String token = tokenFor(id);
        assertThat(me(token).status()).isEqualTo(200);
        me(token.substring(0, 20) + "x.y.z");
        me("garbage");
        clock.advance(Duration.ofMinutes(16));
        me(token);

        String text = logs.allText();
        assertThat(text).doesNotContain(token).doesNotContain(token.split("\\.")[1])
                .doesNotContainIgnoringCase("Bearer ").doesNotContain("Authorization")
                .doesNotContain("customer01@example.com");
    }
}
