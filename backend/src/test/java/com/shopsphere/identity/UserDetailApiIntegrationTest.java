package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp thật cho {@code GET /api/v1/users/{id}} (ticket 0039, ADR 0025): ứng dụng đầy đủ + Postgres 16 thật + HTTP
 * thật ({@link RealHttp}, luôn gửi {@code X-Client-Message-Id} hợp lệ trừ khi dùng {@code sendExact}). Token ADMIN phát
 * bằng {@link JwtTokenService} với {@code perms} có {@code user:read} (quyền kiểm bằng claim, không tra DB). Phủ UD-01..29;
 * MDC ở {@code UserDetailMdcCleanupIntegrationTest}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(UserDetailApiIntegrationTest.TestClockConfig.class)
class UserDetailApiIntegrationTest {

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
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> FIELDS = List.of("id", "username", "email", "status", "roles", "createdAt",
            "updatedAt", "lastLoginAt", "passwordChangedAt");

    @Autowired JdbcTemplate jdbc;
    @Autowired MutableClock clock;
    @Autowired JwtTokenService jwtTokens;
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
        jdbc.update("update identity.roles set deleted_at = null where deleted_at is not null");
    }

    // ---------- helpers ----------

    private UUID insert(String username, String status, Instant updatedAt, Instant lastLogin, Instant pwdChanged,
            boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status, "
                + "created_at, updated_at, last_login_at, password_changed_at, locked_until, failed_login_attempts, "
                + "deleted_at) values (?, ?, ?, 'hash-secret-value', 'Nguyễn Văn A', '0912345678', ?, ?, ?, ?, ?, ?, 3, ?)",
                id, username, username + "@example.com", status, Timestamp.from(T0), Timestamp.from(updatedAt),
                lastLogin == null ? null : Timestamp.from(lastLogin),
                pwdChanged == null ? null : Timestamp.from(pwdChanged),
                "LOCKED".equals(status) ? Timestamp.from(T0.plusSeconds(900)) : null, deleted ? Timestamp.from(T0) : null);
        return id;
    }

    private UUID user(String username) {
        return insert(username, "ACTIVE", T0, null, null, false);
    }

    private void assign(UUID userId, String role) {
        jdbc.update("insert into identity.user_roles (user_id, role_id) "
                + "select ?, id from identity.roles where code = ? and deleted_at is null", userId, role);
    }

    private String adminToken() {
        return jwtTokens.issue(UUID.randomUUID(), List.of("ADMIN"), List.of("user:read", "role:manage")).value();
    }

    private String customerToken() {
        return jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value();
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return h;
    }

    private Response detail(Object id) throws Exception {
        return RealHttp.send(port, "GET", USERS + id, bearer(adminToken()), null);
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

    // ---------- 200 (UD-01..03, 12..16, 21) ----------

    /** UD-01, UD-16, UD-17, UD-21: ADMIN nhận 200, đúng chín trường, giá trị khớp DB, UTC ISO-8601, no-store, không trường nhạy cảm. */
    @Test
    void adminGets200WithContractFields() throws Exception {
        UUID id = insert("customer01", "ACTIVE", T0.plusSeconds(500), T0.plusSeconds(100), T0.plusSeconds(200), false);
        assign(id, "CUSTOMER");

        Response r = detail(id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        JsonNode d = j.path("data");
        List<String> names = new ArrayList<>();
        d.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrderElementsOf(FIELDS);
        assertThat(d.path("id").asText()).isEqualTo(id.toString());
        assertThat(d.path("username").asText()).isEqualTo("customer01");
        assertThat(d.path("email").asText()).isEqualTo("customer01@example.com");
        assertThat(d.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(d.path("roles")).hasSize(1);
        assertThat(d.path("roles").get(0).asText()).isEqualTo("CUSTOMER");
        assertThat(d.path("createdAt").asText()).endsWith("Z");
        assertThat(Instant.parse(d.path("createdAt").asText())).isEqualTo(T0);
        assertThat(Instant.parse(d.path("updatedAt").asText())).isEqualTo(T0.plusSeconds(500));
        assertThat(Instant.parse(d.path("lastLoginAt").asText())).isEqualTo(T0.plusSeconds(100));
        assertThat(Instant.parse(d.path("passwordChangedAt").asText())).isEqualTo(T0.plusSeconds(200));
        assertThat(j.fieldNames().next()).isEqualTo("success");
        assertThat(r.body()).doesNotContain("password_hash").doesNotContain("passwordHash").doesNotContain("hash-secret")
                .doesNotContain("failed").doesNotContain("locked").doesNotContain("deleted").doesNotContain("version")
                .doesNotContain("$2").doesNotContain("phone").doesNotContain("fullName").doesNotContain("token")
                .doesNotContain("session");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
    }

    /** UD-02, UD-03: LOCKED và DISABLED vẫn 200 với status đúng cột (không lộ locked_until, failed_login_attempts). */
    @Test
    void lockedAndDisabledReturn200() throws Exception {
        UUID locked = insert("locked01", "LOCKED", T0, null, null, false);
        UUID disabled = insert("disabled01", "DISABLED", T0, null, null, false);

        Response a = detail(locked);
        Response b = detail(disabled);

        assertThat(a.status()).isEqualTo(200);
        assertThat(json(a).path("data").path("status").asText()).isEqualTo("LOCKED");
        assertThat(a.body()).doesNotContain("lockedUntil").doesNotContain("locked_until")
                .doesNotContain("failedLoginAttempts");
        assertThat(b.status()).isEqualTo(200);
        assertThat(json(b).path("data").path("status").asText()).isEqualTo("DISABLED");
    }

    /** UD-12: user hai vai trò hiệu lực → roles đủ cả hai (sắp theo mã). */
    @Test
    void multipleRolesReturned() throws Exception {
        UUID id = user("two");
        assign(id, "STAFF");
        assign(id, "CUSTOMER");

        JsonNode roles = json(detail(id)).path("data").path("roles");

        assertThat(roles).hasSize(2);
        assertThat(roles.get(0).asText()).isEqualTo("CUSTOMER");
        assertThat(roles.get(1).asText()).isEqualTo("STAFF");
    }

    /** UD-13, UD-14, UD-15: không vai trò → roles rỗng; chưa đăng nhập / chưa đổi mật khẩu → null tường minh (khóa vẫn có mặt). */
    @Test
    void noRolesAndNullTimestamps() throws Exception {
        UUID id = user("fresh");

        JsonNode d = json(detail(id)).path("data");

        assertThat(d.path("roles").isArray()).isTrue();
        assertThat(d.path("roles")).isEmpty();
        assertThat(d.has("lastLoginAt")).isTrue();
        assertThat(d.path("lastLoginAt").isNull()).isTrue();
        assertThat(d.has("passwordChangedAt")).isTrue();
        assertThat(d.path("passwordChangedAt").isNull()).isTrue();
    }

    /** UD-20: vai trò xóa mềm hoặc liên kết user_roles đã thu hồi không có trong roles. */
    @Test
    void deletedRoleOrRevokedAssignmentIsIgnored() throws Exception {
        UUID id = user("target");
        assign(id, "STAFF");
        assign(id, "CUSTOMER");
        UUID revoked = user("revoked");
        assign(revoked, "ADMIN");
        jdbc.update("update identity.user_roles set deleted_at = now() where user_id = ?", revoked);

        assertThat(json(detail(revoked)).path("data").path("roles")).isEmpty();
        jdbc.update("update identity.roles set deleted_at = now() where code = 'STAFF'");

        JsonNode roles = json(detail(id)).path("data").path("roles");
        assertThat(roles).hasSize(1);
        assertThat(roles.get(0).asText()).isEqualTo("CUSTOMER");
    }

    // ---------- xác thực và phân quyền (UD-04..08, 18, 19, 22) ----------

    /** UD-04, UD-19: thiếu Authorization → 401 MISSING_ACCESS_TOKEN, cũng khi id sai định dạng (token đến trước UUID). */
    @Test
    void missingTokenIs401() throws Exception {
        UUID id = user("someone");

        assertError(RealHttp.send(port, "GET", USERS + id, Map.of(), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(RealHttp.send(port, "GET", USERS + "abc", Map.of(), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(RealHttp.send(port, "GET", USERS + id, Map.of("Authorization", "Basic abc"), null), 401,
                ErrorCode.MISSING_ACCESS_TOKEN);
    }

    /** UD-05: Bearer rác, sai chữ ký, bị sửa → 401 INVALID_ACCESS_TOKEN. */
    @Test
    void garbageTokenIs401() throws Exception {
        UUID id = user("someone");
        String good = adminToken();
        for (String bad : new String[] {"garbage", "a.b.c", good + "x", good.substring(0, good.length() - 4) + "AAAA"}) {
            assertError(RealHttp.send(port, "GET", USERS + id, bearer(bad), null), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        }
    }

    /** UD-06, UD-07: token hết hạn → 401 ACCESS_TOKEN_EXPIRED; token sai loại → UNSUPPORTED_TOKEN_TYPE. */
    @Test
    void expiredAndWrongTypeTokens() throws Exception {
        UUID id = user("someone");
        String token = adminToken();
        assertThat(RealHttp.send(port, "GET", USERS + id, bearer(token), null).status()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertError(RealHttp.send(port, "GET", USERS + id, bearer(token), null), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);
        assertError(RealHttp.send(port, "GET", USERS + id, bearer("A".repeat(43)), null), 401,
                ErrorCode.UNSUPPORTED_TOKEN_TYPE);
    }

    /** UD-08: CUSTOMER (không user:read) → 403 FORBIDDEN dạng bao, không lộ dữ liệu của user có thật. */
    @Test
    void tokenWithoutUserReadIs403AndLeaksNothing() throws Exception {
        UUID id = user("secretuser");
        assign(id, "CUSTOMER");
        for (List<String> perms : List.of(List.<String>of(), List.of("product:read"), List.of("role:manage"))) {
            String token = jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), perms).value();

            Response r = RealHttp.send(port, "GET", USERS + id, bearer(token), null);

            assertError(r, 403, ErrorCode.FORBIDDEN);
            assertThat(r.body()).doesNotContain("secretuser").doesNotContain(id.toString());
        }
    }

    /** UD-18: CUSTOMER gọi id sai định dạng hoặc id không tồn tại → vẫn 403 (không dò được user, 403 trước 400/404). */
    @Test
    void forbiddenBeforeUuidAndNotFound() throws Exception {
        UUID real = user("real");
        Map<String, String> h = bearer(customerToken());

        assertError(RealHttp.send(port, "GET", USERS + "abc", h, null), 403, ErrorCode.FORBIDDEN);
        assertError(RealHttp.send(port, "GET", USERS + UUID.randomUUID(), h, null), 403, ErrorCode.FORBIDDEN);
        assertError(RealHttp.send(port, "GET", USERS + real, h, null), 403, ErrorCode.FORBIDDEN);
    }

    /** UD-22: thiếu X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID, đến trước cả 401. */
    @Test
    void missingClientMessageIdIs400BeforeAuth() throws Exception {
        UUID id = user("someone");
        Response noToken = RealHttp.sendExact(port, "GET", USERS + id, Map.of(), null);
        Response withToken = RealHttp.sendExact(port, "GET", USERS + id, bearer(adminToken()), null);

        assertThat(noToken.status()).isEqualTo(400);
        assertThat(json(noToken).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        assertThat(withToken.status()).isEqualTo(400);
        assertThat(json(withToken).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
    }

    /** UD-29: token ADMIN còn hạn của user vừa bị khóa vẫn 200 (quyền theo claim, ADR 0025 hệ quả; cùng mức ADR 0024). */
    @Test
    void tokenOfLockedAdminStillWorksUntilExpiry() throws Exception {
        UUID adminId = user("admin01");
        assign(adminId, "ADMIN");
        UUID target = user("target01");
        String token = jwtTokens.issue(adminId, List.of("ADMIN"), List.of("user:read")).value();
        jdbc.update("update identity.users set status = 'LOCKED' where id = ?", adminId);

        Response r = RealHttp.send(port, "GET", USERS + target, bearer(token), null);

        assertThat(r.status()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertError(RealHttp.send(port, "GET", USERS + target, bearer(token), null), 401,
                ErrorCode.ACCESS_TOKEN_EXPIRED);
    }

    // ---------- id sai / không có (UD-09, 10, 11, 24, 25) ----------

    /** UD-09, UD-24: id sai định dạng (kể cả dạng UUID.fromString chấp nhận) → 400 INVALID_UUID, không echo giá trị, không 500. */
    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", "550e8400-e29b-41d4-a716-44665544000", "550e8400e29b41d4a716446655440000",
            "1-1-1-1-1", "%7B550e8400-e29b-41d4-a716-446655440000%7D", "%20550e8400-e29b-41d4-a716-446655440000",
            "550e8400-e29b-41d4-a716-44665544000g", "marker-secret-id", "550e8400-e29b-41d4-a716-4466554400001"})
    void malformedIdIs400(String id) throws Exception {
        user("someone");

        Response r = RealHttp.send(port, "GET", USERS + id, bearer(adminToken()), null);

        assertError(r, 400, ErrorCode.INVALID_UUID);
        assertThat(r.body()).doesNotContain("marker-secret-id").doesNotContain(id);
    }

    /**
     * UD-24: id có byte NUL ({@code %00}) và dạng lạ khác không bao giờ cho 200 hay 5xx. Tomcat/firewall có thể từ chối ngay
     * ở tầng container bằng trang HTML 400 (không có bao của ứng dụng), nên dùng HttpClient thô thay vì {@link RealHttp}.
     */
    @Test
    void exoticIdsNeverReach500Or200() throws Exception {
        java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                .proxy(java.net.http.HttpClient.Builder.NO_PROXY).build();
        for (String id : new String[] {"%00", "%2e%2e", "..", "%2F", "a%2Fb", "%ff"}) {
            java.net.http.HttpRequest request = java.net.http.HttpRequest
                    .newBuilder(java.net.URI.create("http://127.0.0.1:" + port + USERS + id))
                    .header("Authorization", "Bearer " + adminToken())
                    .header("X-Client-Message-Id", com.shopsphere.support.TestClientMessageId.next()).GET().build();
            int status = client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode();
            assertThat(status).as(id).isBetween(400, 404);
        }
    }

    /** UD-24: UUID chữ hoa là hợp lệ → 200 (cùng user với chữ thường). */
    @Test
    void upperCaseUuidIsAccepted() throws Exception {
        UUID id = user("someone");

        Response r = detail(id.toString().toUpperCase());

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("id").asText()).isEqualTo(id.toString());
    }

    /** UD-10: UUID hợp lệ nhưng không có → 404 USER_NOT_FOUND dạng bao, không echo id. */
    @Test
    void unknownIdIs404() throws Exception {
        UUID unknown = UUID.randomUUID();

        Response r = detail(unknown);

        assertError(r, 404, ErrorCode.USER_NOT_FOUND);
        assertThat(r.body()).doesNotContain(unknown.toString());
    }

    /** UD-11: user đã xóa mềm → 404 USER_NOT_FOUND, y hệt id không tồn tại (không phân biệt được). */
    @Test
    void softDeletedUserIs404() throws Exception {
        UUID deleted = insert("gone", "ACTIVE", T0, null, null, true);
        assign(deleted, "CUSTOMER");

        Response r = detail(deleted);

        assertError(r, 404, ErrorCode.USER_NOT_FOUND);
        assertThat(r.body()).doesNotContain("gone");
        assertThat(json(r).path("error")).isEqualTo(json(detail(UUID.randomUUID())).path("error"));
    }

    /** UD-25: query thừa (?id=, ?status=) bị bỏ qua, chỉ dùng id của đường dẫn. */
    @Test
    void extraQueryParametersAreIgnored() throws Exception {
        UUID id = user("pathuser");
        UUID other = user("otheruser");

        Response r = RealHttp.send(port, "GET", USERS + id + "?id=" + other + "&status=LOCKED",
                bearer(adminToken()), null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("username").asText()).isEqualTo("pathuser");
    }

    // ---------- method khác (UD-23) ----------

    /** UD-23: POST/PUT trên (DELETE có handler từ ticket 0042) /users/{id} và đường dẫn sâu hơn không phải 200 và không đổi dữ liệu. */
    @Test
    void otherMethodsAreDeniedAndDataUnchanged() throws Exception {
        UUID id = user("keepme");
        int before = jdbc.queryForObject("select count(*) from identity.users", Integer.class);

        // PATCH đã có handler từ ticket 0040 (quyền user:update); xem UserUpdateApiIntegrationTest.
        for (String method : new String[] {"POST", "PUT"}) {
            Response r = RealHttp.send(port, method, USERS + id, bearer(adminToken()),
                    method.equals("DELETE") ? null : "{}");
            assertThat(r.status()).as(method).isEqualTo(405);
            assertThat(java.util.Arrays.stream(r.header("Allow").split("\\s*,\\s*")).collect(java.util.stream.Collectors.toSet()))
                    .as("Allow là tập GET, PATCH, DELETE (ticket 0042)").containsExactlyInAnyOrder("GET", "PATCH", "DELETE");
            assertThat(json(r).path("error").path("code").asText()).isEqualTo("METHOD_NOT_ALLOWED");
            // Không token → 401, thiếu user:read → 403 (thứ tự 401 → 403 → 405).
            assertThat(RealHttp.send(port, method, USERS + id, Map.of(), method.equals("DELETE") ? null : "{}")
                    .status()).as(method + " no token").isEqualTo(401);
            assertThat(RealHttp.send(port, method, USERS + id, bearer(customerToken()),
                    method.equals("DELETE") ? null : "{}").status()).as(method + " customer").isEqualTo(403);
        }
        assertThat(RealHttp.send(port, "GET", USERS + id + "/roles", bearer(adminToken()), null).status())
                .isIn(401, 403, 404);
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isEqualTo(before);
        assertThat(jdbc.queryForObject("select username from identity.users where id = ?", String.class, id))
                .isEqualTo("keepme");
    }

    // ---------- hạ tầng (UD-26), log (UD-27) ----------

    /** UD-26: DB tạm thời lỗi → 503 SERVICE_UNAVAILABLE, lỗi khác → 500; không lộ chi tiết. */
    @Test
    void databaseFailuresAre503Or500WithoutDetails() throws Exception {
        UUID id = user("someone");

        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host")).when(userRepository)
                .findByIdAndDeletedAtIsNull(any());
        Response unavailable = detail(id);
        assertError(unavailable, 503, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(unavailable.body()).doesNotContain("secret-host").doesNotContain("someone");
        assertThat(logs.allText()).doesNotContain("secret-host");

        doThrow(new IllegalStateException("boom: secret detail")).when(userRepository).findByIdAndDeletedAtIsNull(any());
        Response failed = detail(id);
        assertError(failed, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(failed.body()).doesNotContain("boom").doesNotContain("secret");

        reset(userRepository);
        assertThat(detail(id).status()).isEqualTo(200);
    }

    /** UD-27: log không chứa access token, Authorization, email, username hay giá trị id sai; lượt gọi hợp lệ có userId trong MDC. */
    @Test
    void logsNeverContainTokensEmailsOrBadIds() throws Exception {
        UUID target = user("customer01");
        UUID caller = UUID.randomUUID();
        String token = jwtTokens.issue(caller, List.of("ADMIN"), List.of("user:read")).value();
        String forbidden = customerToken();

        assertThat(RealHttp.send(port, "GET", USERS + target, bearer(token), null).status()).isEqualTo(200);
        assertThat(RealHttp.send(port, "GET", USERS + target, bearer(forbidden), null).status()).isEqualTo(403);
        RealHttp.send(port, "GET", USERS + target, bearer(token.substring(0, 20) + "x.y.z"), null);
        assertThat(RealHttp.send(port, "GET", USERS + "marker-secret-id", bearer(token), null).status()).isEqualTo(400);
        assertThat(RealHttp.send(port, "GET", USERS + UUID.randomUUID(), bearer(token), null).status()).isEqualTo(404);
        clock.advance(Duration.ofMinutes(16));
        RealHttp.send(port, "GET", USERS + target, bearer(token), null);

        String text = logs.allText();
        assertThat(text).doesNotContain(token).doesNotContain(forbidden).doesNotContain(token.split("\\.")[1])
                .doesNotContainIgnoringCase("Bearer ").doesNotContain("Authorization")
                .doesNotContain("customer01").doesNotContain("@example.com");
        // Dòng log truy cập của CorrelationFilter ghi đường dẫn thô của mọi request (hành vi chung của mọi endpoint); mọi
        // logger khác (xử lý lỗi, service) không được chứa giá trị id sai.
        assertThat(logs.entries().stream().filter(e -> !e.logger().endsWith("CorrelationFilter"))
                .map(LogCapture.Entry::text)).noneMatch(t -> t.contains("marker-secret-id"));
        assertThat(logs.entries().stream().filter(e -> caller.toString().equals(e.context().get("userId"))))
                .as("lượt gọi hợp lệ phải có dòng log mang userId").isNotEmpty();
    }
}
