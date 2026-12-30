package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.CaptchaTestSupport;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp thật cho {@code PATCH /api/v1/users/{id}} (ticket 0040, ADR 0026): ứng dụng đầy đủ + Postgres 16 thật + HTTP
 * thật ({@link RealHttp}). Token ADMIN phát bằng {@link JwtTokenService} với {@code perms} có {@code user:update} (quyền
 * kiểm bằng claim). Không transactional, dọn dữ liệu sau mỗi test. Gồm các test đua ghi thật (hai request cùng username;
 * hai ADMIN khóa nhau) và test rollback khi ghi sự kiện hoặc thu hồi token lỗi. Phủ UU-01..54; MDC ở
 * {@code UserUpdateMdcCleanupIntegrationTest}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(UserUpdateApiIntegrationTest.TestClockConfig.class)
class UserUpdateApiIntegrationTest {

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

    private static final String USERS = "/api/v1/users/";
    private static final Instant T0 = Instant.parse("2026-12-20T08:30:00Z");
    private static final String PASSWORD = "StrongPass123";
    private static final ObjectMapper JSON = new ObjectMapper();
    /** Response gọn của PATCH (ADR 0027 điểm 1): đúng sáu khóa, không roles/createdAt/lastLoginAt/passwordChangedAt. */
    private static final List<String> FIELDS = List.of("id", "username", "email", "status", "updatedAt", "revokedSessions");

    @Autowired JdbcTemplate jdbc;
    @Autowired MutableClock clock;
    @Autowired JwtTokenService jwtTokens;
    @Autowired PasswordEncoder encoder;
    @Autowired RecordingCaptchaAnswerGenerator captchaAnswers;
    @LocalServerPort int port;
    @MockitoSpyBean UserRepository userRepository;
    @MockitoSpyBean SecurityEventRepository eventRepository;
    @MockitoSpyBean RefreshTokenRepository tokenRepository;
    @MockitoSpyBean RoleRepository roleRepository;

    private LogCapture logs;
    private UUID adminId;
    private String adminToken;

    /** Dọn dữ liệu, tạo một ADMIN gọi API và bắt log. */
    @BeforeEach
    void setUp() {
        wipe();
        clock.useSystemTime();
        logs = new LogCapture();
        adminId = admin("caller_admin");
        adminToken = tokenOf(adminId);
    }

    /** Gỡ bộ bắt log, gỡ spy, trả đồng hồ và dọn dữ liệu. */
    @AfterEach
    void tearDown() {
        logs.close();
        reset(userRepository, eventRepository, tokenRepository, roleRepository);
        clock.useSystemTime();
        wipe();
    }

    private void wipe() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
        jdbc.update("update identity.roles set deleted_at = null where deleted_at is not null");
    }

    // ---------- helpers ----------

    private UUID insert(String username, String email, String status, Instant lockedUntil, int failed, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status, "
                + "created_at, updated_at, locked_until, failed_login_attempts, deleted_at) "
                + "values (?, ?, ?, ?, 'Nguyễn Văn A', '0912345678', ?, ?, ?, ?, ?, ?)",
                id, username, email, encoder.encode(PASSWORD), status, Timestamp.from(T0), Timestamp.from(T0),
                lockedUntil == null ? null : Timestamp.from(lockedUntil), failed, deleted ? Timestamp.from(T0) : null);
        return id;
    }

    private UUID user(String username) {
        return insert(username, username.toLowerCase() + "@example.com", "ACTIVE", null, 0, false);
    }

    private UUID admin(String username) {
        UUID id = user(username);
        assign(id, "ADMIN");
        return id;
    }

    private void assign(UUID userId, String role) {
        jdbc.update("insert into identity.user_roles (user_id, role_id) "
                + "select ?, id from identity.roles where code = ? and deleted_at is null", userId, role);
    }

    private String tokenOf(UUID sub) {
        return jwtTokens.issue(sub, List.of("ADMIN"), List.of("user:read", "user:update")).value();
    }

    private void addRefreshTokens(UUID userId, int count) {
        for (int i = 0; i < count; i++) {
            jdbc.update("insert into identity.refresh_tokens (user_id, family_id, token_hash, expires_at, created_at) "
                    + "values (?, ?, ?, ?, ?)", userId, UUID.randomUUID(),
                    UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""),
                    Timestamp.from(Instant.now().plus(Duration.ofDays(7))), Timestamp.from(Instant.now()));
        }
    }

    private int activeRefreshTokens(UUID userId) {
        return jdbc.queryForObject("select count(*) from identity.refresh_tokens where user_id = ? and revoked_at is null",
                Integer.class, userId);
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        h.put("Content-Type", "application/json");
        return h;
    }

    private Response patch(Object id, String body) throws Exception {
        return patchAs(adminToken, id, body);
    }

    private Response patchAs(String token, Object id, String body) throws Exception {
        return RealHttp.send(port, "PATCH", USERS + id, bearer(token), body);
    }

    private static JsonNode json(Response r) throws Exception {
        return JSON.readTree(r.body());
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
        assertThat(r.body()).doesNotContain("Bearer").doesNotContain("Exception").doesNotContain("at com.");
    }

    /** Dòng DB của user (cột có thể đổi) để so sánh trước/sau. */
    private Map<String, Object> row(UUID id) {
        return jdbc.queryForMap("select username, email, status, updated_at, locked_until, failed_login_attempts, "
                + "deleted_at from identity.users where id = ?", id);
    }

    private List<Map<String, Object>> events(UUID userId) {
        return jdbc.queryForList("select event_type, user_id, actor_user_id, result, ip_address, metadata::text as metadata "
                + "from identity.user_security_events where user_id = ? order by created_at, id", userId);
    }

    private List<String> eventTypes(UUID userId) {
        return events(userId).stream().map(e -> (String) e.get("event_type")).toList();
    }

    private int totalEvents() {
        return jdbc.queryForObject("select count(*) from identity.user_security_events", Integer.class);
    }

    // ---------- thành công (UU-01..03, 12, 19, 20, 26, 51) ----------

    /** UU-01, UU-43: đổi email → 200, đủ chín trường, no-store, updatedAt tăng, ghi EMAIL_CHANGED (actor là người gọi); không trường nhạy cảm. */
    @Test
    void adminChangesEmail() throws Exception {
        UUID id = user("customer01");
        assign(id, "CUSTOMER");

        Response r = patch(id, "{\"email\":\"  New.Mail@Example.com \"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isTrue();
        JsonNode d = j.path("data");
        List<String> names = new ArrayList<>();
        d.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrderElementsOf(FIELDS);
        assertThat(d.path("email").asText()).isEqualTo("New.Mail@Example.com");
        assertThat(d.path("username").asText()).isEqualTo("customer01");
        assertThat(d.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(d.path("revokedSessions").asInt()).isZero();
        assertThat(d.path("revokedSessions").isInt()).isTrue();
        assertThat(Instant.parse(d.path("updatedAt").asText())).isAfter(T0.plusSeconds(60));
        for (String leaked : new String[] {"roles", "createdAt", "lastLoginAt", "passwordChangedAt", "passwordHash", "hash",
                "failed", "locked", "deleted", "version", "token"}) {
            assertThat(r.body()).as(leaked).doesNotContain(leaked);
        }
        List<Map<String, Object>> events = events(id);
        assertThat(events).hasSize(1);
        assertThat(events.get(0).get("event_type")).isEqualTo("EMAIL_CHANGED");
        assertThat(events.get(0).get("result")).isEqualTo("SUCCESS");
        assertThat(events.get(0).get("actor_user_id")).isEqualTo(adminId);
        assertThat((String) events.get(0).get("metadata")).contains("customer01@example.com")
                .contains("New.Mail@Example.com").contains("clientMessageId");
        // UV-26: GET chi tiết vẫn đầy đủ (không đổi 0039) và khớp các trường chung với response gọn.
        JsonNode got = json(RealHttp.send(port, "GET", USERS + id, bearer(adminToken), null)).path("data");
        assertThat(got.has("roles")).isTrue();
        assertThat(got.has("createdAt")).isTrue();
        for (String common : new String[] {"id", "username", "email", "status", "updatedAt"}) {
            assertThat(got.path(common)).as(common).isEqualTo(d.path(common));
        }
    }

    /** UU-02: đổi username → 200, USERNAME_CHANGED với trước/sau. */
    @Test
    void adminChangesUsername() throws Exception {
        UUID id = user("customer01");

        Response r = patch(id, "{\"username\":\"customer01_updated\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("username").asText()).isEqualTo("customer01_updated");
        assertThat(eventTypes(id)).containsExactly("USERNAME_CHANGED");
        assertThat((String) events(id).get(0).get("metadata")).contains("customer01").contains("customer01_updated");
    }

    /** UU-03: đổi cả ba trường cùng lúc → 200; mỗi thay đổi một sự kiện. */
    @Test
    void adminChangesAllThree() throws Exception {
        UUID id = user("customer01");
        addRefreshTokens(id, 1);

        Response r = patch(id, "{\"username\":\"customer_new\",\"email\":\"n@example.com\",\"status\":\"DISABLED\"}");

        assertThat(r.status()).isEqualTo(200);
        JsonNode d = json(r).path("data");
        assertThat(d.path("username").asText()).isEqualTo("customer_new");
        assertThat(d.path("email").asText()).isEqualTo("n@example.com");
        assertThat(d.path("status").asText()).isEqualTo("DISABLED");
        assertThat(eventTypes(id)).containsExactlyInAnyOrder("USERNAME_CHANGED", "EMAIL_CHANGED", "ACCOUNT_DISABLED");
        assertThat(activeRefreshTokens(id)).isZero();
    }

    /** UU-12: chỉ gửi email → username và status giữ nguyên. */
    @Test
    void omittedFieldsStayTheSame() throws Exception {
        UUID id = insert("keepme_01", "keep@example.com", "LOCKED", null, 0, false);

        assertThat(patch(id, "{\"email\":\"other@example.com\"}").status()).isEqualTo(200);

        Map<String, Object> row = row(id);
        assertThat(row.get("username")).isEqualTo("keepme_01");
        assertThat(row.get("status")).isEqualTo("LOCKED");
    }

    /** UU-19: biên username 4 và 50 ký tự, có `_` `.` và khoảng trắng đầu/cuối được cắt. */
    @Test
    void usernameBoundariesAndTrim() throws Exception {
        UUID id = user("customer01");

        assertThat(patch(id, "{\"username\":\"ab_.\"}").status()).isEqualTo(200);
        assertThat(row(id).get("username")).isEqualTo("ab_.");
        String fifty = "u".repeat(50);
        assertThat(patch(id, "{\"username\":\"  " + fifty + "  \"}").status()).isEqualTo(200);
        assertThat(row(id).get("username")).isEqualTo(fifty);
    }

    /** UU-20: email 255 ký tự hợp lệ → 200 (đủ cột), 256 → 400. */
    @Test
    void emailLengthBoundary() throws Exception {
        UUID id = user("customer01");
        String ok = "e".repeat(255 - "@example.com".length()) + "@example.com";

        assertThat(patch(id, "{\"email\":\"" + ok + "\"}").status()).isEqualTo(200);
        assertThat(row(id).get("email")).isEqualTo(ok);
        assertError(patch(id, "{\"email\":\"x" + ok + "\"}"), 400, ErrorCode.VALIDATION_ERROR);
    }

    /** UU-26: đổi cách viết hoa/thường của chính username (loại trừ chính mình) → 200, USERNAME_CHANGED. */
    @Test
    void caseOnlyChangeOfOwnUsernameIsAllowed() throws Exception {
        UUID id = user("Customer01");

        Response r = patch(id, "{\"username\":\"customer01\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(row(id).get("username")).isEqualTo("customer01");
        assertThat(eventTypes(id)).containsExactly("USERNAME_CHANGED");
    }

    /** UU-51, UU-39: user đích là ADMIN (không cuối) hoặc ADMIN cuối chỉ đổi email/username → 200, roles còn đủ. */
    @Test
    void adminTargetCanChangeEmailAndUsernameEvenWhenLast() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId);
        UUID lastAdmin = admin("only_admin");
        assign(lastAdmin, "CUSTOMER");
        UUID caller = user("staff_caller"); // người gọi không phải ADMIN, chỉ có user:update
        assign(caller, "STAFF");

        Response r = patchAs(tokenOf(caller), lastAdmin, "{\"email\":\"renamed@example.com\",\"username\":\"only_admin2\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").has("roles")).isFalse();
    }

    // ---------- xác thực, phân quyền (UU-04..09, 45..48) ----------

    /** UU-04: thiếu Authorization → 401 MISSING_ACCESS_TOKEN, dữ liệu không đổi. */
    @Test
    void missingTokenIs401() throws Exception {
        UUID id = user("target01");
        Map<String, Object> before = row(id);

        assertError(RealHttp.send(port, "PATCH", USERS + id, Map.of("Content-Type", "application/json"),
                "{\"email\":\"x@example.com\"}"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(RealHttp.send(port, "PATCH", USERS + id,
                Map.of("Content-Type", "application/json", "Authorization", "Basic abc"), "{}"), 401,
                ErrorCode.MISSING_ACCESS_TOKEN);

        assertThat(row(id)).isEqualTo(before);
    }

    /** UU-05: Bearer rác, hết hạn, token sai loại → 401 đúng mã. */
    @Test
    void invalidExpiredAndWrongTypeTokens() throws Exception {
        UUID id = user("target01");
        for (String bad : new String[] {"garbage", "a.b.c", adminToken + "x"}) {
            assertError(patchAs(bad, id, "{\"email\":\"x@example.com\"}"), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        }
        assertError(patchAs("A".repeat(43), id, "{\"email\":\"x@example.com\"}"), 401, ErrorCode.UNSUPPORTED_TOKEN_TYPE);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertError(patchAs(adminToken, id, "{\"email\":\"x@example.com\"}"), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);
        assertThat(row(id).get("email")).isEqualTo("target01@example.com");
    }

    /** UU-06: CUSTOMER hoặc chỉ có user:read → 403 FORBIDDEN, dữ liệu không đổi, không lộ user. */
    @Test
    void withoutUserUpdateIs403AndNothingChanges() throws Exception {
        UUID id = user("secretuser");
        Map<String, Object> before = row(id);
        String customer = jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value();
        String readOnly = jwtTokens.issue(UUID.randomUUID(), List.of("STAFF"), List.of("user:read")).value();

        for (String token : new String[] {customer, readOnly}) {
            Response r = patchAs(token, id, "{\"status\":\"LOCKED\"}");
            assertError(r, 403, ErrorCode.FORBIDDEN);
            assertThat(r.body()).doesNotContain("secretuser").doesNotContain(id.toString());
        }

        assertThat(row(id)).isEqualTo(before);
        assertThat(totalEvents()).isZero();
    }

    /** UU-07: CUSTOMER với id sai định dạng, id không tồn tại, body hỏng hoặc rỗng → vẫn 403 (403 trước 400/404/body). */
    @Test
    void forbiddenComesBeforeEveryOtherCheck() throws Exception {
        UUID real = user("real");
        String customer = jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value();

        assertError(patchAs(customer, "abc", "{\"email\":\"a@b.com\"}"), 403, ErrorCode.FORBIDDEN);
        assertError(patchAs(customer, UUID.randomUUID(), "{\"email\":\"a@b.com\"}"), 403, ErrorCode.FORBIDDEN);
        assertError(patchAs(customer, real, "not json"), 403, ErrorCode.FORBIDDEN);
        assertError(patchAs(customer, real, "{}"), 403, ErrorCode.FORBIDDEN);
        assertError(patchAs(customer, real, null), 403, ErrorCode.FORBIDDEN);
    }

    /** UU-45: thiếu X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID, đến trước cả 401. */
    @Test
    void missingClientMessageIdIs400BeforeAuth() throws Exception {
        UUID id = user("target01");

        Response noToken = RealHttp.sendExact(port, "PATCH", USERS + id, Map.of("Content-Type", "application/json"), "{}");
        Response withToken = RealHttp.sendExact(port, "PATCH", USERS + id, bearer(adminToken), "{\"email\":\"a@b.com\"}");

        for (Response r : new Response[] {noToken, withToken}) {
            assertThat(r.status()).isEqualTo(400);
            assertThat(json(r).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        }
        assertThat(row(id).get("email")).isEqualTo("target01@example.com");
    }

    /** UU-46: Content-Type khác JSON hoặc thiếu → 415 UNSUPPORTED_MEDIA_TYPE dạng bao, dữ liệu không đổi. */
    @Test
    void nonJsonContentTypeIs415() throws Exception {
        UUID id = user("target01");
        Map<String, String> text = new LinkedHashMap<>();
        text.put("Authorization", "Bearer " + adminToken);
        text.put("Content-Type", "text/plain");
        Map<String, String> none = new LinkedHashMap<>();
        none.put("Authorization", "Bearer " + adminToken);

        assertError(RealHttp.send(port, "PATCH", USERS + id, text, "{\"email\":\"a@b.com\"}"), 415,
                ErrorCode.UNSUPPORTED_MEDIA_TYPE);
        Response noType = RealHttp.send(port, "PATCH", USERS + id, none, "{\"email\":\"a@b.com\"}");
        assertThat(noType.status()).isIn(400, 415);
        assertThat(row(id).get("email")).isEqualTo("target01@example.com");
    }

    /** UU-47, UU-48: POST/PUT vẫn 405 (Allow là tập GET, PATCH, DELETE), PATCH /users 405, GET cần user:read, PATCH chỉ cần user:update. */
    @Test
    void methodsAndPermissionsAreIndependent() throws Exception {
        UUID id = user("target01");
        for (String method : new String[] {"POST", "PUT"}) {
            Response r = RealHttp.send(port, method, USERS + id, bearer(adminToken), method.equals("DELETE") ? null : "{}");
            assertThat(r.status()).as(method).isEqualTo(405);
            assertThat(java.util.Arrays.stream(r.header("Allow").split("\\s*,\\s*")).collect(java.util.stream.Collectors.toSet()))
                    .as("Allow là tập GET, PATCH, DELETE (ticket 0042)").containsExactlyInAnyOrder("GET", "PATCH", "DELETE");
        }
        Response collection = RealHttp.send(port, "PATCH", "/api/v1/users", bearer(adminToken), "{}");
        assertThat(collection.status()).isEqualTo(405);
        assertThat(collection.header("Allow")).isEqualTo("GET");
        assertThat(RealHttp.send(port, "GET", USERS + id, bearer(adminToken), null).status()).isEqualTo(200);

        String updateOnly = jwtTokens.issue(adminId, List.of("ADMIN"), List.of("user:update")).value();
        assertError(RealHttp.send(port, "GET", USERS + id, bearer(updateOnly), null), 403, ErrorCode.FORBIDDEN);
        assertThat(patchAs(updateOnly, id, "{\"email\":\"upd@example.com\"}").status()).isEqualTo(200);
    }

    // ---------- tự cập nhật, id, tồn tại (UU-08..11) ----------

    /** UU-08: sub = {id} → 403 SELF_UPDATE_NOT_ALLOWED với mọi body hợp lệ (kể cả chỉ đổi email); dữ liệu không đổi. */
    @Test
    void selfUpdateIsForbidden() throws Exception {
        Map<String, Object> before = row(adminId);

        for (String body : new String[] {"{\"email\":\"mine@example.com\"}", "{\"username\":\"newself01\"}",
                "{\"status\":\"LOCKED\"}", "{\"status\":\"DISABLED\"}"}) {
            assertError(patch(adminId, body), 403, ErrorCode.SELF_UPDATE_NOT_ALLOWED);
        }

        assertThat(row(adminId)).isEqualTo(before);
        assertThat(totalEvents()).isZero();
    }

    /** UU-09: id sai định dạng → 400 INVALID_UUID (trước cả kiểm body), không echo giá trị. */
    @ParameterizedTest
    @CsvSource({"abc", "550e8400-e29b-41d4-a716-44665544000", "1-1-1-1-1", "marker-secret-id"})
    void malformedIdIs400(String id) throws Exception {
        Response r = patch(id, "not json at all");

        assertError(r, 400, ErrorCode.INVALID_UUID);
        assertThat(r.body()).doesNotContain(id);
    }

    /** UU-10: UUID hợp lệ không tồn tại → 404 USER_NOT_FOUND, không echo id. */
    @Test
    void unknownIdIs404() throws Exception {
        UUID unknown = UUID.randomUUID();

        Response r = patch(unknown, "{\"email\":\"a@b.com\"}");

        assertError(r, 404, ErrorCode.USER_NOT_FOUND);
        assertThat(r.body()).doesNotContain(unknown.toString());
    }

    /** UU-11: user đã xóa mềm → 404 y hệt id không tồn tại, không đổi gì. */
    @Test
    void softDeletedUserIs404() throws Exception {
        UUID gone = insert("gone_user", "gone@example.com", "ACTIVE", null, 0, true);

        Response r = patch(gone, "{\"email\":\"revived@example.com\"}");

        assertError(r, 404, ErrorCode.USER_NOT_FOUND);
        assertThat(json(r).path("error")).isEqualTo(json(patch(UUID.randomUUID(), "{\"email\":\"a@b.com\"}")).path("error"));
        assertThat(row(gone).get("email")).isEqualTo("gone@example.com");
        assertThat(totalEvents()).isZero();
    }

    /** UV-14, UV-15: 404 đến trước validate body (ADR 0027 điểm 3): id lạ hoặc user đã xóa mềm + body sai → 404. */
    @Test
    void userLookupComesBeforeBodyValidation() throws Exception {
        UUID gone = insert("gone_user", "gone@example.com", "ACTIVE", null, 0, true);
        for (String bad : new String[] {"{}", "{\"email\":\"bad\"}", "{\"status\":\"FOO\"}", "{\"roles\":[]}", "not json",
                "[]", null}) {
            assertError(patch(UUID.randomUUID(), bad), 404, ErrorCode.USER_NOT_FOUND);
            assertError(patch(gone, bad), 404, ErrorCode.USER_NOT_FOUND);
        }
    }

    /** UV-13: chính mình + body sai (hoặc không body) → 403 SELF_UPDATE_NOT_ALLOWED (self trước validate body). */
    @Test
    void selfUpdateComesBeforeBodyValidation() throws Exception {
        Map<String, Object> before = row(adminId);
        for (String bad : new String[] {"{}", "{\"status\":\"FOO\"}", "{\"roles\":[\"ADMIN\"]}", "{\"email\":null}", "not json",
                "[]", null}) {
            assertError(patch(adminId, bad), 403, ErrorCode.SELF_UPDATE_NOT_ALLOWED);
        }
        assertThat(row(adminId)).isEqualTo(before);
        assertThat(totalEvents()).isZero();
    }

    /** UV-18: id sai định dạng + body sai → 400 INVALID_UUID (UUID trước 404, self và body). */
    @Test
    void invalidUuidComesBeforeEverythingButAuth() throws Exception {
        for (String bad : new String[] {"{}", "{\"status\":\"FOO\"}", "not json", null}) {
            assertError(patch("abc", bad), 400, ErrorCode.INVALID_UUID);
        }
    }

    /** UV-17: người không có user:update + id sai + body sai → 403 FORBIDDEN (403 trước mọi thứ). */
    @Test
    void forbiddenBeatsInvalidUuidAndBadBody() throws Exception {
        String customer = jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value();
        String readOnly = jwtTokens.issue(UUID.randomUUID(), List.of("STAFF"), List.of("user:read")).value();
        for (String token : new String[] {customer, readOnly}) {
            assertError(patchAs(token, "abc", "{\"status\":\"FOO\"}"), 403, ErrorCode.FORBIDDEN);
        }
    }

    /** UV-20: STAFF có user:update nhưng không có role ADMIN vẫn PATCH được (chỉ kiểm permission, ADR 0027 điểm 4). */
    @Test
    void permissionAloneIsEnoughNoAdminRoleRequired() throws Exception {
        UUID id = user("target01");
        String staff = jwtTokens.issue(UUID.randomUUID(), List.of("STAFF"), List.of("user:update")).value();

        Response r = patchAs(staff, id, "{\"email\":\"staff.changed@example.com\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("email").asText()).isEqualTo("staff.changed@example.com");
    }

    // ---------- body sai (UU-13..22, 52) ----------

    /** UU-13..17, 21: các dạng body sai → đúng status và mã; dữ liệu và sự kiện không đổi. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"email\":null}|VALIDATION_ERROR", "{\"username\":null}|VALIDATION_ERROR", "{\"status\":null}|VALIDATION_ERROR",
            "{\"email\":\"\"}|VALIDATION_ERROR", "{\"email\":\"   \"}|VALIDATION_ERROR", "{\"username\":\"\"}|VALIDATION_ERROR",
            "{}|INVALID_REQUEST", "[]|INVALID_REQUEST", "{\"email\":|INVALID_REQUEST", "{\"status\":1}|VALIDATION_ERROR",
            "{\"roles\":[\"ADMIN\"]}|UNSUPPORTED_FIELD", "{\"password\":\"x\"}|UNSUPPORTED_FIELD", "{\"id\":\"x\"}|UNSUPPORTED_FIELD",
            "{\"passwordHash\":\"x\"}|UNSUPPORTED_FIELD", "{\"deletedAt\":null}|UNSUPPORTED_FIELD",
            "{\"version\":1}|UNSUPPORTED_FIELD", "{\"deleted_at\":\"x\"}|UNSUPPORTED_FIELD",
            "{\"email\":\"ok@example.com\",\"roles\":[]}|UNSUPPORTED_FIELD",
            "{\"status\":\"FOO\"}|VALIDATION_ERROR", "{\"status\":\"active\"}|VALIDATION_ERROR",
            "{\"status\":\"DELETED\"}|VALIDATION_ERROR", "{\"username\":\"abc\"}|VALIDATION_ERROR",
            "{\"username\":\"a b c d\"}|VALIDATION_ERROR", "{\"username\":\"a@bcd\"}|VALIDATION_ERROR",
            "{\"username\":\"tên_có_dấu\"}|VALIDATION_ERROR", "{\"email\":\"plain\"}|VALIDATION_ERROR",
            "{\"email\":\"a@b\"}|VALIDATION_ERROR", "{\"username\":\"c\\u0430t_01\"}|VALIDATION_ERROR"})
    void badBodiesAreRejectedAndNothingChanges(String body, String code) throws Exception {
        UUID id = user("target01");
        Map<String, Object> before = row(id);

        Response r = patch(id, body);

        assertError(r, 400, ErrorCode.valueOf(code));
        assertThat(row(id)).isEqualTo(before);
        assertThat(totalEvents()).isZero();
    }

    /** UV-11: không có body (không gửi nội dung) → 400 INVALID_REQUEST (không còn mã riêng cho body rỗng). */
    @Test
    void absentBodyIsInvalidRequest() throws Exception {
        UUID id = user("target01");

        assertError(patch(id, null), 400, ErrorCode.INVALID_REQUEST);
    }

    /** UU-18: username sai → details nêu `username`, không echo giá trị gửi lên. */
    @Test
    void invalidUsernameDetailsNameFieldOnly() throws Exception {
        UUID id = user("target01");

        Response r = patch(id, "{\"username\":\"bad name!\"}");

        assertError(r, 400, ErrorCode.VALIDATION_ERROR);
        assertThat(json(r).path("error").path("details").has("username")).isTrue();
        assertThat(r.body()).doesNotContain("bad name");
    }

    /** UU-22: một trường sai kèm trường hợp lệ → 400 và trường hợp lệ KHÔNG được áp dụng (atomic). */
    @Test
    void oneBadFieldRejectsTheWholeRequest() throws Exception {
        UUID id = user("target01");
        Map<String, Object> before = row(id);

        Response r = patch(id, "{\"username\":\"valid_name\",\"email\":\"invalid\",\"status\":\"LOCKED\"}");

        assertError(r, 400, ErrorCode.VALIDATION_ERROR);
        assertThat(json(r).path("error").path("details").has("email")).isTrue();
        assertThat(row(id)).isEqualTo(before);
    }

    /** UU-17: trường lạ đi kèm trường hợp lệ → không áp dụng gì. */
    @Test
    void unsupportedFieldBlocksValidSiblings() throws Exception {
        UUID id = user("target01");
        assign(id, "CUSTOMER");
        Map<String, Object> before = row(id);

        assertError(patch(id, "{\"email\":\"new@example.com\",\"roles\":[\"ADMIN\"]}"), 400, ErrorCode.UNSUPPORTED_FIELD);

        assertThat(row(id)).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where user_id = ?", Integer.class, id))
                .isEqualTo(1);
    }

    // ---------- trùng lặp (UU-23..27) ----------

    /** UU-23: username trùng người khác, mọi cách viết → 409 USERNAME_ALREADY_EXISTS, không đổi. */
    @ParameterizedTest
    @CsvSource({"bob_01", "BOB_01", "Bob_01"})
    void duplicateUsernameIs409(String attempt) throws Exception {
        user("Bob_01");
        UUID id = user("target01");

        Response r = patch(id, "{\"username\":\"" + attempt + "\"}");

        assertError(r, 409, ErrorCode.USERNAME_ALREADY_EXISTS);
        assertThat(row(id).get("username")).isEqualTo("target01");
        assertThat(totalEvents()).isZero();
    }

    /** UU-24: email trùng, không phân biệt hoa/thường → 409 EMAIL_ALREADY_EXISTS. */
    @Test
    void duplicateEmailIs409() throws Exception {
        insert("other_01", "a@x.com", "ACTIVE", null, 0, false);
        UUID id = user("target01");

        assertError(patch(id, "{\"email\":\"A@X.com\"}"), 409, ErrorCode.EMAIL_ALREADY_EXISTS);
        assertError(patch(id, "{\"email\":\"a@x.com\"}"), 409, ErrorCode.EMAIL_ALREADY_EXISTS);

        assertThat(row(id).get("email")).isEqualTo("target01@example.com");
    }

    /** UU-25: username/email của user đã xóa mềm không được tái sử dụng → 409. */
    @Test
    void softDeletedUserKeepsItsNameAndEmail() throws Exception {
        insert("ghost_user", "ghost@example.com", "ACTIVE", null, 0, true);
        UUID id = user("target01");

        assertError(patch(id, "{\"username\":\"Ghost_User\"}"), 409, ErrorCode.USERNAME_ALREADY_EXISTS);
        assertError(patch(id, "{\"email\":\"GHOST@example.com\"}"), 409, ErrorCode.EMAIL_ALREADY_EXISTS);
        assertThat(row(id).get("username")).isEqualTo("target01");
    }

    /** Một trường trùng kèm trường hợp lệ khác → 409 và không trường nào được áp dụng (atomic). */
    @Test
    void conflictRollsBackOtherValidFields() throws Exception {
        user("taken_name");
        UUID id = user("target01");
        Map<String, Object> before = row(id);

        assertError(patch(id, "{\"email\":\"fresh@example.com\",\"username\":\"taken_name\",\"status\":\"LOCKED\"}"), 409,
                ErrorCode.USERNAME_ALREADY_EXISTS);

        assertThat(row(id)).isEqualTo(before);
    }

    /** UU-27: mọi giá trị chuẩn hóa bằng hiện tại → 200, updatedAt không đổi, không sự kiện, không thu hồi. */
    @Test
    void noOpKeepsUpdatedAtAndWritesNothing() throws Exception {
        UUID id = user("Customer01");
        addRefreshTokens(id, 2);
        Map<String, Object> before = row(id);

        Response r = patch(id, "{\"username\":\" Customer01 \",\"email\":\"customer01@example.com\",\"status\":\"ACTIVE\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(Instant.parse(json(r).path("data").path("updatedAt").asText())).isEqualTo(T0);
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isZero(); // UV-08
        assertThat(row(id)).isEqualTo(before);
        assertThat(totalEvents()).isZero();
        assertThat(activeRefreshTokens(id)).isEqualTo(2);
    }

    /** Thêm một refresh token đã thu hồi hoặc đã hết hạn (không tính là phiên còn hiệu lực). */
    private void addDeadToken(UUID userId, boolean revoked) {
        Timestamp past = Timestamp.from(T0.minus(Duration.ofDays(1))); // theo đồng hồ giả của test (T0)
        jdbc.update("insert into identity.refresh_tokens (user_id, family_id, token_hash, expires_at, created_at, revoked_at) "
                + "values (?, ?, ?, ?, ?, ?)", userId, UUID.randomUUID(),
                UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""),
                revoked ? Timestamp.from(Instant.now().plus(Duration.ofDays(7))) : past, Timestamp.from(T0.minus(Duration.ofDays(2))),
                revoked ? past : null);
    }

    /** UV-04: 2 token còn hiệu lực + 1 đã thu hồi + 1 đã hết hạn → DISABLED: revokedSessions = 2 (chỉ token chuyển trạng thái). */
    @Test
    void revokedSessionsCountsOnlyTokensRevokedByThisRequest() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 2);
        addDeadToken(id, true);
        addDeadToken(id, false);

        Response r = patch(id, "{\"status\":\"DISABLED\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isEqualTo(2);
        // Chỉ token hết hạn (chưa bị thu hồi) còn nguyên: câu lệnh không đụng token hết hạn hay token đã thu hồi.
        assertThat(activeRefreshTokens(id)).isEqualTo(1);
    }

    /** UV-05: user LOCKED không còn token → DISABLED: 200, revokedSessions = 0. */
    @Test
    void revokedSessionsIsZeroWhenNoTokensLeft() throws Exception {
        UUID id = insert("target01", "target01@example.com", "LOCKED", null, 0, false);

        Response r = patch(id, "{\"status\":\"DISABLED\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("status").asText()).isEqualTo("DISABLED");
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isZero();
    }

    /** UV-06: chỉ đổi username/email của user có 3 token → revokedSessions = 0, token còn nguyên. */
    @Test
    void identityChangesDoNotRevokeSessions() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 3);

        Response r = patch(id, "{\"username\":\"target_two\",\"email\":\"two@example.com\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isZero();
        assertThat(activeRefreshTokens(id)).isEqualTo(3);
    }

    /** UV-07: mở khóa (LOCKED/DISABLED → ACTIVE) → revokedSessions = 0. */
    @Test
    void activatingReportsZeroRevokedSessions() throws Exception {
        UUID locked = insert("locked_one", "locked1@example.com", "LOCKED", null, 0, false);
        UUID disabled = insert("disabled_one", "disabled1@example.com", "DISABLED", null, 0, false);

        for (UUID id : new UUID[] {locked, disabled}) {
            Response r = patch(id, "{\"status\":\"ACTIVE\"}");
            assertThat(r.status()).isEqualTo(200);
            assertThat(json(r).path("data").path("revokedSessions").asInt()).isZero();
        }
    }

    /** UV-09: đổi email và khóa cùng request, user có 2 token → revokedSessions = 2, updatedAt mới, đủ hai sự kiện. */
    @Test
    void emailChangePlusLockReportsRevokedSessions() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 2);

        Response r = patch(id, "{\"email\":\"both@example.com\",\"status\":\"LOCKED\"}");

        assertThat(r.status()).isEqualTo(200);
        JsonNode d = json(r).path("data");
        assertThat(d.path("revokedSessions").asInt()).isEqualTo(2);
        assertThat(Instant.parse(d.path("updatedAt").asText())).isAfter(T0.plusSeconds(60));
        assertThat(eventTypes(id)).containsExactlyInAnyOrder("EMAIL_CHANGED", "ACCOUNT_LOCKED");
    }

    /** UV-22: ADMIN cuối bị khóa → 409, không thu hồi token, response lỗi không có revokedSessions. */
    @Test
    void lastAdminConflictRevokesNothingAndHasNoRevokedSessions() throws Exception {
        UUID b = admin("admin_b");
        jdbc.update("update identity.users set status = 'DISABLED' where id = ?", adminId);
        addRefreshTokens(b, 2);

        Response r = patchAs(tokenOf(UUID.randomUUID()), b, "{\"status\":\"LOCKED\"}");

        assertError(r, 409, ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
        assertThat(r.body()).doesNotContain("revokedSessions");
        assertThat(activeRefreshTokens(b)).isEqualTo(2);
    }

    /**
     * UV-23: hai request song song cùng khóa một user có 3 token: tổng revokedSessions đúng 3 (một request 3, request kia 0),
     * không thu hồi hai lần; lặp nhiều vòng và cả biến thể LOCKED + DISABLED song song.
     */
    @Test
    void parallelLocksCountEachRevokedTokenOnce() throws Exception {
        for (int i = 0; i < 12; i++) {
            UUID id = user("parallel_" + i);
            addRefreshTokens(id, 3);
            String second = i % 2 == 0 ? "LOCKED" : "DISABLED";

            List<Response> results = runConcurrently(List.<Callable<Response>>of(
                    () -> patch(id, "{\"status\":\"LOCKED\"}"), () -> patch(id, "{\"status\":\"" + second + "\"}")));

            assertThat(results).as("vòng " + i).allMatch(r -> r.status() == 200);
            List<Integer> counts = results.stream().map(r -> {
                try {
                    return json(r).path("data").path("revokedSessions").asInt();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).sorted().toList();
            assertThat(counts).as("vòng " + i).containsExactly(0, 3);
            assertThat(activeRefreshTokens(id)).isZero();
        }
    }

    /** UU-28: chỉ một trường đổi, các trường khác no-op → chỉ một sự kiện, updatedAt tăng. */
    @Test
    void onlyTheChangedFieldProducesAnEvent() throws Exception {
        UUID id = user("Customer01");

        Response r = patch(id, "{\"username\":\"Customer01\",\"email\":\"changed@example.com\",\"status\":\"ACTIVE\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(eventTypes(id)).containsExactly("EMAIL_CHANGED");
        assertThat(Instant.parse(json(r).path("data").path("updatedAt").asText())).isAfter(T0.plusSeconds(60));
    }

    // ---------- trạng thái (UU-29..35, 53, 54) ----------

    /** UU-29, UU-54: ACTIVE → LOCKED thu hồi cả 3 refresh token, locked_until NULL, ACCOUNT_LOCKED có source=ADMIN_MANUAL; token của user khác không bị đụng. */
    @Test
    void lockRevokesAllRefreshTokens() throws Exception {
        UUID id = user("target01");
        UUID bystander = user("bystander_1");
        addRefreshTokens(id, 3);
        addRefreshTokens(bystander, 2);

        Response r = patch(id, "{\"status\":\"LOCKED\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("status").asText()).isEqualTo("LOCKED");
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isEqualTo(3); // UV-03
        assertThat(activeRefreshTokens(id)).isZero();
        assertThat(activeRefreshTokens(bystander)).isEqualTo(2);
        assertThat(row(id).get("locked_until")).isNull();
        Map<String, Object> event = events(id).get(0);
        assertThat(event.get("event_type")).isEqualTo("ACCOUNT_LOCKED");
        assertThat((String) event.get("metadata")).contains("\"source\": \"ADMIN_MANUAL\"").contains("\"revokedSessions\": 3");
        assertThat(event.get("actor_user_id")).isEqualTo(adminId);
    }

    /** UU-30: ACTIVE → DISABLED thu hồi token, ACCOUNT_DISABLED. */
    @Test
    void disableRevokesTokens() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 3);

        assertThat(patch(id, "{\"status\":\"DISABLED\"}").status()).isEqualTo(200);

        assertThat(activeRefreshTokens(id)).isZero();
        assertThat(eventTypes(id)).containsExactly("ACCOUNT_DISABLED");
    }

    /** UU-31: LOCKED do đăng nhập sai → ACTIVE reset bộ đếm và mốc khóa, ACCOUNT_ACTIVATED, đăng nhập lại được. */
    @Test
    void activateAfterAutoLockResetsLockoutAndAllowsLogin() throws Exception {
        UUID id = insert("target01", "target01@example.com", "LOCKED", Instant.now().plus(Duration.ofMinutes(10)), 5, false);

        Response blocked = login("target01");
        assertThat(blocked.status()).isEqualTo(423);

        assertThat(patch(id, "{\"status\":\"ACTIVE\"}").status()).isEqualTo(200);

        Map<String, Object> row = row(id);
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("locked_until")).isNull();
        assertThat(row.get("failed_login_attempts")).isEqualTo(0);
        assertThat(eventTypes(id)).contains("ACCOUNT_ACTIVATED").doesNotContain("USERNAME_CHANGED", "EMAIL_CHANGED");
        assertThat(login("target01").status()).isEqualTo(200);
    }

    /** UU-32: DISABLED → ACTIVE reset như UU-31. */
    @Test
    void activateFromDisabled() throws Exception {
        UUID id = insert("target01", "target01@example.com", "DISABLED", null, 3, false);

        assertThat(patch(id, "{\"status\":\"ACTIVE\"}").status()).isEqualTo(200);

        assertThat(row(id).get("failed_login_attempts")).isEqualTo(0);
        assertThat(row(id).get("status")).isEqualTo("ACTIVE");
        assertThat(login("target01").status()).isEqualTo(200);
    }

    /** UU-33: khóa tay không có locked_until nên chờ quá 15 phút vẫn bị khóa (không tự mở), còn DISABLED cũng không tự mở. */
    @Test
    void manualLockNeverAutoUnlocks() throws Exception {
        UUID id = user("target01");
        assertThat(patch(id, "{\"status\":\"LOCKED\"}").status()).isEqualTo(200);

        clock.advance(Duration.ofMinutes(16));

        assertThat(row(id).get("locked_until")).isNull();
        // Khóa tay chỉ trả 401 chung (không lộ trạng thái khóa, ADR 0019); không có locked_until nên không tự mở.
        assertThat(login("target01").status()).isEqualTo(401);
        assertThat(row(id).get("status")).isEqualTo("LOCKED");
        clock.advance(Duration.ofDays(2));
        assertThat(login("target01").status()).isEqualTo(401);
        assertThat(row(id).get("status")).isEqualTo("LOCKED");
        assertThat(eventTypes(id)).doesNotContain("ACCOUNT_UNLOCKED");
    }

    /** UU-34: LOCKED → DISABLED → ACCOUNT_DISABLED, thu hồi token còn lại. */
    @Test
    void lockedToDisabled() throws Exception {
        UUID id = insert("target01", "target01@example.com", "LOCKED", null, 0, false);
        addRefreshTokens(id, 1);

        assertThat(patch(id, "{\"status\":\"DISABLED\"}").status()).isEqualTo(200);

        assertThat(activeRefreshTokens(id)).isZero();
        assertThat(eventTypes(id)).containsExactly("ACCOUNT_DISABLED");
    }

    /** UU-35: DISABLED → LOCKED cho phép, locked_until NULL, ACCOUNT_LOCKED. */
    @Test
    void disabledToLocked() throws Exception {
        UUID id = insert("target01", "target01@example.com", "DISABLED", null, 0, false);

        Response r = patch(id, "{\"status\":\"LOCKED\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("status").asText()).isEqualTo("LOCKED");
        assertThat(row(id).get("locked_until")).isNull();
        assertThat(eventTypes(id)).containsExactly("ACCOUNT_LOCKED");
    }

    /** ADR 0026 điểm 6: user đang LOCKED do đăng nhập sai mà ADMIN đặt LOCKED lại → no-op (giữ locked_until, không sự kiện). */
    @Test
    void lockingAnAutoLockedUserIsNoOp() throws Exception {
        UUID id = insert("target01", "target01@example.com", "LOCKED", Instant.now().plus(Duration.ofMinutes(10)), 5, false);
        Map<String, Object> before = row(id);

        assertThat(patch(id, "{\"status\":\"LOCKED\"}").status()).isEqualTo(200);

        assertThat(row(id)).isEqualTo(before);
        assertThat(totalEvents()).isZero();
    }

    /** UU-53: access token còn hạn của user vừa bị khóa vẫn dùng được tới khi hết hạn (ADR 0026 hệ quả); refresh token thì bị thu hồi ngay. */
    @Test
    void lockedUsersAccessTokenWorksUntilExpiryButRefreshTokensAreRevoked() throws Exception {
        UUID id = admin("second_admin");
        String targetToken = tokenOf(id);
        addRefreshTokens(id, 1);

        assertThat(patch(id, "{\"status\":\"LOCKED\"}").status()).isEqualTo(200);

        assertThat(activeRefreshTokens(id)).isZero();
        assertThat(RealHttp.send(port, "GET", USERS + adminId, bearer(targetToken), null).status()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertError(RealHttp.send(port, "GET", USERS + adminId, bearer(targetToken), null), 401,
                ErrorCode.ACCESS_TOKEN_EXPIRED);
    }

    // ---------- ADMIN cuối (UU-36, 37, 38) ----------

    /** UU-36: chỉ một ADMIN ACTIVE là đích; người gọi là STAFF có user:update → LOCKED rồi DISABLED đều 409, không đổi, không thu hồi token. */
    @Test
    void lastActiveAdminCannotBeLockedOrDisabled() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId);
        UUID onlyAdmin = admin("only_admin");
        addRefreshTokens(onlyAdmin, 2);
        Map<String, Object> before = row(onlyAdmin);

        for (String status : new String[] {"LOCKED", "DISABLED"}) {
            assertError(patch(onlyAdmin, "{\"status\":\"" + status + "\"}"), 409, ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
        }
        assertError(patch(onlyAdmin, "{\"email\":\"zzz@example.com\",\"status\":\"LOCKED\"}"), 409,
                ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);

        assertThat(row(onlyAdmin)).isEqualTo(before);
        assertThat(activeRefreshTokens(onlyAdmin)).isEqualTo(2);
        assertThat(totalEvents()).isZero();
    }

    /** UU-36: ADMIN khác đã bị khóa/vô hiệu hóa/xóa mềm hoặc bị gỡ vai trò không được tính → vẫn 409. */
    @Test
    void inactiveAdminsDoNotCountAsAnotherAdmin() throws Exception {
        UUID target = admin("target_admin");
        jdbc.update("update identity.users set status = 'DISABLED' where id = ?", adminId);
        UUID deleted = insert("deleted_adm", "deleted_adm@example.com", "ACTIVE", null, 0, true);
        assign(deleted, "ADMIN");

        assertError(patchAs(tokenOf(adminId), target, "{\"status\":\"LOCKED\"}"), 409, ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
    }

    /** UU-37: có 2 ADMIN ACTIVE → ADMIN A khóa ADMIN B thành công (còn A). */
    @Test
    void oneOfTwoAdminsCanBeLocked() throws Exception {
        UUID b = admin("admin_b");
        addRefreshTokens(b, 1);

        Response r = patch(b, "{\"status\":\"LOCKED\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("revokedSessions").asInt()).isEqualTo(1); // UV-21
        assertThat(activeRefreshTokens(b)).isZero();
        assertThat(activeAdmins()).isEqualTo(1);
    }

    private int activeAdmins() {
        return jdbc.queryForObject("select count(*) from identity.users u where u.status = 'ACTIVE' and u.deleted_at is null "
                + "and exists (select 1 from identity.user_roles ur join identity.roles r on r.id = ur.role_id "
                + "where ur.user_id = u.id and ur.deleted_at is null and r.deleted_at is null and r.code = 'ADMIN')",
                Integer.class);
    }

    // ---------- đua ghi thật (UU-38, 40) ----------

    /** Chạy các việc cùng lúc (cùng xuất phát bằng một rào) và trả kết quả; mỗi việc tối đa 30 giây. */
    private static <T> List<T> runConcurrently(List<Callable<T>> jobs) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(jobs.size());
        try {
            CyclicBarrier start = new CyclicBarrier(jobs.size());
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> job : jobs) {
                futures.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return job.call();
                }));
            }
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Rào ép hai luồng cùng dừng ở một điểm rồi mới đi tiếp (đan xen có chủ đích). Mỗi luồng chỉ bị chặn ở lần đầu tới
     * rào; quá hạn thì cứ chạy tiếp (không làm treo test khác). Repository của Spring Data là proxy nên không gọi
     * {@code callRealMethod} được: câu trả lời giả lập tự tính kết quả bằng JDBC rồi mới qua rào.
     */
    private static final class Gate {
        private final CyclicBarrier barrier = new CyclicBarrier(2);
        private final ThreadLocal<Boolean> passed = new ThreadLocal<>();

        void pass() {
            if (passed.get() != null) {
                return;
            }
            passed.set(true);
            try {
                barrier.await(5, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                // Không đủ hai luồng tới: bỏ qua.
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private List<String> effectiveRoles(UUID userId) {
        return jdbc.queryForList("select distinct r.code from identity.user_roles ur join identity.roles r on r.id = ur.role_id "
                + "where ur.user_id = ? and ur.deleted_at is null and r.deleted_at is null order by r.code", String.class, userId);
    }

    /**
     * UU-40 (đua có chủ đích): hai request cùng đặt username mới cho hai user khác nhau; rào ép CẢ HAI cùng qua bước kiểm
     * trùng (đều thấy "chưa ai dùng") rồi mới ghi, nên lớp bảo vệ cuối (unique index {@code ux_users_username_lower} →
     * 409) là thứ quyết định: một 200, một 409 USERNAME_ALREADY_EXISTS, không 500, đúng một sự kiện.
     */
    @Test
    void twoRequestsSameUsernameBothPassPrecheckThenIndexDecides() throws Exception {
        UUID u1 = user("racer_one");
        UUID u2 = user("racer_two");
        Gate gate = new Gate();
        doAnswer(inv -> {
            boolean taken = jdbc.queryForObject("select exists (select 1 from identity.users where lower(username) = "
                    + "lower(?) and id <> ?)", Boolean.class, inv.getArgument(0), inv.getArgument(1));
            gate.pass();
            return taken;
        }).when(userRepository).existsUsernameIncludingDeletedExcluding(any(), any());

        List<Response> results = runConcurrently(List.<Callable<Response>>of(
                () -> patch(u1, "{\"username\":\"same_name_01\"}"), () -> patch(u2, "{\"username\":\"same_name_01\"}")));

        List<Integer> statuses = results.stream().map(Response::status).sorted().toList();
        assertThat(statuses).containsExactly(200, 409);
        Response loser = results.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
        assertError(loser, 409, ErrorCode.USERNAME_ALREADY_EXISTS);
        assertThat(jdbc.queryForObject("select count(*) from identity.users where username = 'same_name_01'",
                Integer.class)).isEqualTo(1);
        assertThat(totalEvents()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = "
                + "'USERNAME_CHANGED'", Integer.class)).isEqualTo(1);
    }

    /** UU-40 (đua tự nhiên): lặp nhiều lần hai request cùng username không rào; luôn đúng một 200 và một 409, không 500. */
    @Test
    void twoRequestsSameUsernameRepeatedly() throws Exception {
        for (int i = 0; i < 12; i++) {
            UUID u1 = user("natural_a" + i);
            UUID u2 = user("natural_b" + i);
            String name = "contested_" + i;

            List<Response> results = runConcurrently(List.<Callable<Response>>of(
                    () -> patch(u1, "{\"username\":\"" + name + "\"}"), () -> patch(u2, "{\"username\":\"" + name + "\"}")));

            assertThat(results.stream().map(Response::status).sorted().toList()).as("vòng " + i).containsExactly(200, 409);
            assertThat(jdbc.queryForObject("select count(*) from identity.users where username = ?", Integer.class, name))
                    .isEqualTo(1);
        }
    }

    /** UU-40: cùng email đua nhau tương tự → một 200, một 409 EMAIL_ALREADY_EXISTS (chặn cuối bằng ux_users_email_lower). */
    @Test
    void twoRequestsSameEmailBothPassPrecheckThenIndexDecides() throws Exception {
        UUID u1 = user("email_racer1");
        UUID u2 = user("email_racer2");
        Gate gate = new Gate();
        doAnswer(inv -> {
            boolean taken = jdbc.queryForObject("select exists (select 1 from identity.users where lower(email) = "
                    + "lower(?) and id <> ?)", Boolean.class, inv.getArgument(0), inv.getArgument(1));
            gate.pass();
            return taken;
        }).when(userRepository).existsEmailIncludingDeletedExcluding(any(), any());

        List<Response> results = runConcurrently(List.<Callable<Response>>of(
                () -> patch(u1, "{\"email\":\"same@example.com\"}"), () -> patch(u2, "{\"email\":\"SAME@example.com\"}")));

        assertThat(results.stream().map(Response::status).sorted().toList()).containsExactly(200, 409);
        Response loser = results.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
        assertError(loser, 409, ErrorCode.EMAIL_ALREADY_EXISTS);
    }

    /**
     * UU-38 (đua có chủ đích): hai ADMIN ACTIVE A, B là tất cả; cùng lúc A khóa B và B khóa A. Rào ép CẢ HAI đã khóa dòng
     * đích của mình và cùng tới ngay trước bước khóa bất biến rồi mới đi tiếp; chỉ khóa advisory dùng chung mới tuần tự hóa được
     * hai bên. Kết quả bắt buộc: đúng một 200 và một 409 LAST_ACTIVE_ADMIN_PROTECTED; sau cùng còn đúng 1 ADMIN ACTIVE.
     */
    @Test
    void twoAdminsLockingEachOtherNeverLeavesZeroAdmins() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId);
        UUID a = admin("admin_a");
        UUID b = admin("admin_b");
        Gate gate = new Gate();
        // Điểm ngay trước bước khóa bất biến trong writer: lúc này mỗi bên đã khóa dòng đích của mình.
        doAnswer(inv -> {
            gate.pass();
            return effectiveRoles(inv.getArgument(0));
        }).when(roleRepository).findEffectiveCodesByUserId(any());

        List<Response> results = runConcurrently(List.<Callable<Response>>of(
                () -> patchAs(tokenOf(a), b, "{\"status\":\"LOCKED\"}"),
                () -> patchAs(tokenOf(b), a, "{\"status\":\"LOCKED\"}")));

        assertThat(results.stream().map(Response::status).sorted().toList()).containsExactly(200, 409);
        Response loser = results.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
        assertError(loser, 409, ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
        assertThat(activeAdmins()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = "
                + "'ACCOUNT_LOCKED'", Integer.class)).isEqualTo(1);
    }

    /** UU-38 (đua tự nhiên): lặp nhiều vòng hai ADMIN khóa/vô hiệu hóa nhau không rào; bất biến "còn ≥ 1 ADMIN ACTIVE" luôn đúng. */
    @Test
    void twoAdminsLockingEachOtherRepeatedly() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId);
        for (int i = 0; i < 12; i++) {
            UUID a = admin("loop_a" + i);
            UUID b = admin("loop_b" + i);
            String status = i % 2 == 0 ? "LOCKED" : "DISABLED";

            List<Response> results = runConcurrently(List.<Callable<Response>>of(
                    () -> patchAs(tokenOf(a), b, "{\"status\":\"" + status + "\"}"),
                    () -> patchAs(tokenOf(b), a, "{\"status\":\"" + status + "\"}")));

            assertThat(results.stream().map(Response::status).sorted().toList()).as("vòng " + i).containsExactly(200, 409);
            assertThat(activeAdmins()).as("vòng " + i).isEqualTo(1);
            jdbc.update("delete from identity.user_roles where user_id in (?, ?)", a, b);
            jdbc.update("update identity.users set status = 'DISABLED' where id in (?, ?)", a, b);
        }
    }

    /** Ba ADMIN ACTIVE, hai request đồng thời khóa hai người khác nhau (người thứ ba gọi): luôn còn ít nhất 1 ADMIN ACTIVE. */
    @Test
    void twoConcurrentLocksAmongThreeAdminsKeepOne() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId);
        UUID a = admin("tri_a");
        UUID b = admin("tri_b");
        UUID c = admin("tri_c");

        List<Response> results = runConcurrently(List.<Callable<Response>>of(
                () -> patchAs(tokenOf(a), b, "{\"status\":\"LOCKED\"}"),
                () -> patchAs(tokenOf(a), c, "{\"status\":\"LOCKED\"}")));

        assertThat(results).allMatch(r -> r.status() == 200);
        assertThat(activeAdmins()).isEqualTo(1);
        // Request thứ ba khóa nốt A (người duy nhất còn lại) bằng token của B (đã bị khóa trong DB nhưng token còn hạn).
        assertError(patchAs(tokenOf(b), a, "{\"status\":\"LOCKED\"}"), 409, ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
        assertThat(activeAdmins()).isEqualTo(1);
    }

    // ---------- rollback (UU-41, 42), hạ tầng (UU-49) ----------

    /** UU-41: ghi sự kiện bảo mật lỗi → rollback toàn bộ: user, token và sự kiện không đổi; không 200 (500 INTERNAL_SERVER_ERROR dạng bao). */
    @Test
    void eventWriteFailureRollsEverythingBack() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 2);
        Map<String, Object> before = row(id);
        doThrow(new IllegalStateException("boom: secret detail")).when(eventRepository).save(any());

        Response r = patch(id, "{\"email\":\"changed@example.com\",\"status\":\"LOCKED\"}");

        assertError(r, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(r.body()).doesNotContain("boom").doesNotContain("secret");
        assertThat(row(id)).isEqualTo(before);
        assertThat(activeRefreshTokens(id)).isEqualTo(2);
        assertThat(totalEvents()).isZero();
        reset(eventRepository);
        assertThat(patch(id, "{\"email\":\"changed@example.com\"}").status()).isEqualTo(200);
    }

    /** UU-42: thu hồi refresh token lỗi → rollback: trạng thái user (đã flush) không đổi, không sự kiện. */
    @Test
    void tokenRevocationFailureRollsEverythingBack() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 2);
        Map<String, Object> before = row(id);
        doThrow(new IllegalStateException("revoke failed")).when(tokenRepository)
                .revokeActiveReturningFamilies(any(), any());

        Response r = patch(id, "{\"username\":\"renamed_01\",\"status\":\"LOCKED\"}");

        assertError(r, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(row(id)).isEqualTo(before);
        assertThat(activeRefreshTokens(id)).isEqualTo(2);
        assertThat(totalEvents()).isZero();
    }

    /** UU-49: DB tạm thời lỗi → 503 SERVICE_UNAVAILABLE không lộ chi tiết; lỗi khác → 500; sau khi hết lỗi chạy lại bình thường. */
    @Test
    void databaseFailuresAre503Or500() throws Exception {
        UUID id = user("target01");

        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host")).when(userRepository)
                .findByIdForUpdate(any());
        Response unavailable = patch(id, "{\"email\":\"a@example.com\"}");
        assertError(unavailable, 503, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(unavailable.body()).doesNotContain("secret-host");
        assertThat(logs.allText()).doesNotContain("secret-host");

        doThrow(new IllegalStateException("boom")).when(userRepository).findByIdForUpdate(any());
        assertError(patch(id, "{\"email\":\"a@example.com\"}"), 500, ErrorCode.INTERNAL_SERVER_ERROR);

        reset(userRepository);
        assertThat(patch(id, "{\"email\":\"a@example.com\"}").status()).isEqualTo(200);
    }

    // ---------- log, audit, rò rỉ (UU-43, 44) ----------

    /** UU-44: log không chứa token, Authorization, mật khẩu, bản băm, email hay username; audit không chứa mật khẩu/token. */
    @Test
    void logsAndAuditAreClean() throws Exception {
        UUID id = user("customer01");
        addRefreshTokens(id, 1);
        String forbidden = jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value();

        assertThat(patch(id, "{\"email\":\"audit.target@example.com\",\"username\":\"audit_name01\"}").status()).isEqualTo(200);
        assertThat(patch(id, "{\"status\":\"LOCKED\"}").status()).isEqualTo(200);
        assertThat(patch(id, "{\"email\":\"dup@example.com\",\"roles\":[]}").status()).isEqualTo(400);
        assertThat(patchAs(forbidden, id, "{\"status\":\"ACTIVE\"}").status()).isEqualTo(403);
        assertThat(patch(adminId, "{\"status\":\"LOCKED\"}").status()).isEqualTo(403);
        assertThat(patch(id, "{\"username\":\"caller_admin\"}").status()).isEqualTo(409);
        assertThat(patch("marker-secret-id", "{}").status()).isEqualTo(400);

        String text = logs.allText();
        assertThat(text).doesNotContain(adminToken).doesNotContain(forbidden).doesNotContain(adminToken.split("\\.")[1])
                .doesNotContainIgnoringCase("Bearer ").doesNotContain("Authorization").doesNotContain(PASSWORD)
                .doesNotContain("$2a$").doesNotContain("@example.com").doesNotContain("audit.target")
                .doesNotContain("audit_name01").doesNotContain("customer01").doesNotContain("caller_admin");
        String audit = jdbc.queryForList("select metadata::text from identity.user_security_events", String.class).toString();
        assertThat(audit).doesNotContain(PASSWORD).doesNotContain("$2a$").doesNotContainIgnoringCase("token")
                .doesNotContainIgnoringCase("password").doesNotContain("hash");
        assertThat(logs.entries().stream().filter(e -> e.context().get("userId") != null)).isNotEmpty();
    }

    /** UU-43: không response nào (200 hoặc lỗi) chứa trường nhạy cảm; luôn no-store. */
    @Test
    void noSensitiveDataInAnyResponse() throws Exception {
        UUID id = insert("target01", "target01@example.com", "LOCKED", Instant.now().plusSeconds(600), 5, false);
        List<Response> responses = List.of(patch(id, "{\"status\":\"ACTIVE\"}"), patch(id, "{\"email\":\"x@example.com\"}"),
                patch(id, "{}"), patch(UUID.randomUUID(), "{\"email\":\"y@example.com\"}"));

        for (Response r : responses) {
            assertThat(r.header("Cache-Control")).contains("no-store");
            assertThat(r.body()).doesNotContain("passwordHash").doesNotContain("hash").doesNotContain("failed")
                    .doesNotContain("lockedUntil").doesNotContain("locked_until").doesNotContain("deletedAt")
                    .doesNotContain("version").doesNotContain("$2a$");
        }
    }

    // ---------- tiện ích đăng nhập ----------

    private Response login(String identifier) throws Exception {
        String body = CaptchaTestSupport.loginJson(port, captchaAnswers, identifier, PASSWORD);
        return RealHttp.send(port, "POST", "/api/v1/auth/login", Map.of("Content-Type", "application/json"), body);
    }
}
