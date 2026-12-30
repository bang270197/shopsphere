package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.User;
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
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
 * Test tích hợp thật cho {@code DELETE /api/v1/users/{id}} (ticket 0042, ADR 0028): ứng dụng đầy đủ + Postgres 16 thật + HTTP
 * thật ({@link RealHttp}). Token phát bằng {@link JwtTokenService} với {@code perms} có {@code user:delete} (quyền kiểm bằng
 * claim). Không transactional, dọn dữ liệu sau mỗi test. Gồm đua ghi thật (hai request xóa cùng user; hai ADMIN xóa nhau; xóa
 * và PATCH đồng thời; lost update), rollback khi ghi sự kiện hoặc thu hồi token lỗi. Phủ XD-01..38; MDC ở
 * {@code UserDeleteMdcCleanupIntegrationTest}; migration V5 ở {@code UserDeleteMigrationTest}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(UserDeleteApiIntegrationTest.TestClockConfig.class)
class UserDeleteApiIntegrationTest {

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
    private static final List<String> FIELDS = List.of("id", "deleted", "deletedAt", "revokedSessions");
    private static final List<String> ALL_PERMS = List.of("user:read", "user:update", "user:delete");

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

    /** Dọn dữ liệu, tạo một người gọi (ADMIN có đủ quyền) và bắt log. */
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

    private UUID insert(String username, String email, String status, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status, "
                + "created_at, updated_at, deleted_at) values (?, ?, ?, ?, 'Nguyễn Văn A', '0912345678', ?, ?, ?, ?)",
                id, username, email, encoder.encode(PASSWORD), status, Timestamp.from(T0), Timestamp.from(T0),
                deleted ? Timestamp.from(T0) : null);
        return id;
    }

    private UUID user(String username) {
        return insert(username, username.toLowerCase() + "@example.com", "ACTIVE", false);
    }

    private UUID userWithStatus(String username, String status) {
        return insert(username, username.toLowerCase() + "@example.com", status, false);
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
        return jwtTokens.issue(sub, List.of("ADMIN"), ALL_PERMS).value();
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

    private Response del(Object id) throws Exception {
        return delAs(adminToken, id);
    }

    private Response delAs(String token, Object id) throws Exception {
        return RealHttp.send(port, "DELETE", USERS + id, bearer(token), null);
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
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        assertThat(r.body()).doesNotContain("Bearer").doesNotContain("Exception").doesNotContain("at com.");
    }

    private Map<String, Object> row(UUID id) {
        return jdbc.queryForMap("select username, email, status, updated_at, deleted_at from identity.users where id = ?", id);
    }

    private Instant deletedAt(UUID id) {
        Timestamp t = jdbc.queryForObject("select deleted_at from identity.users where id = ?", Timestamp.class, id);
        return t == null ? null : t.toInstant();
    }

    private List<Map<String, Object>> events(UUID userId) {
        return jdbc.queryForList("select event_type, user_id, actor_user_id, result, metadata::text as metadata "
                + "from identity.user_security_events where user_id = ? order by created_at, id", userId);
    }

    private int deletedEvents() {
        return jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ACCOUNT_DELETED'",
                Integer.class);
    }

    private int totalEvents() {
        return jdbc.queryForObject("select count(*) from identity.user_security_events", Integer.class);
    }

    private int activeAdmins() {
        return jdbc.queryForObject("select count(*) from identity.users u where u.status = 'ACTIVE' and u.deleted_at is null "
                + "and exists (select 1 from identity.user_roles ur join identity.roles r on r.id = ur.role_id "
                + "where ur.user_id = u.id and ur.deleted_at is null and r.deleted_at is null and r.code = 'ADMIN')",
                Integer.class);
    }

    private List<String> effectiveRoles(UUID userId) {
        return jdbc.queryForList("select distinct r.code from identity.user_roles ur join identity.roles r on r.id = ur.role_id "
                + "where ur.user_id = ? and ur.deleted_at is null and r.deleted_at is null order by r.code", String.class, userId);
    }

    private int userRows() {
        return jdbc.queryForObject("select count(*) from identity.users", Integer.class);
    }

    // ---------- thành công (XD-01..03, 07..12) ----------

    /** XD-01, XD-07, XD-12, XD-31: xóa ACTIVE → 200, đúng bốn khóa, no-store, deleted_at = updated_at = data.deletedAt, dòng vẫn còn; không dữ liệu cá nhân. */
    @Test
    void adminDeletesActiveUser() throws Exception {
        UUID id = user("customer01");
        assign(id, "CUSTOMER");
        int rows = userRows();

        Response r = del(id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isTrue();
        JsonNode d = j.path("data");
        List<String> names = new ArrayList<>();
        d.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrderElementsOf(FIELDS);
        assertThat(d.path("id").asText()).isEqualTo(id.toString());
        assertThat(d.path("deleted").isBoolean()).isTrue();
        assertThat(d.path("deleted").asBoolean()).isTrue();
        assertThat(d.path("revokedSessions").isInt()).isTrue();
        Instant deletedAt = Instant.parse(d.path("deletedAt").asText());
        assertThat(deletedAt).isAfter(T0);
        assertThat(deletedAt(id)).isEqualTo(deletedAt);
        assertThat(((Timestamp) row(id).get("updated_at")).toInstant()).isEqualTo(deletedAt);
        assertThat(userRows()).isEqualTo(rows);
        assertThat(r.body()).doesNotContain("customer01").doesNotContain("example.com").doesNotContain("username")
                .doesNotContain("email").doesNotContain("hash").doesNotContain("password");
    }

    /** XD-02, XD-03, XD-26: xóa được user LOCKED và DISABLED; ADMIN LOCKED/DISABLED là ADMIN cuối vẫn xóa được (không còn ACTIVE). */
    @Test
    void deletesLockedAndDisabledUsers() throws Exception {
        UUID locked = userWithStatus("locked01", "LOCKED");
        UUID disabled = userWithStatus("disabled01", "DISABLED");
        UUID lockedAdmin = userWithStatus("lockedadm", "LOCKED");
        assign(lockedAdmin, "ADMIN");
        UUID disabledAdmin = userWithStatus("disabledadm", "DISABLED");
        assign(disabledAdmin, "ADMIN");

        for (UUID id : List.of(locked, disabled, lockedAdmin, disabledAdmin)) {
            assertThat(del(id).status()).as(id.toString()).isEqualTo(200);
            assertThat(deletedAt(id)).isNotNull();
        }
        assertThat(events(locked).get(0).get("metadata").toString()).contains("\"oldStatus\": \"LOCKED\"");
        assertThat(events(disabled).get(0).get("metadata").toString()).contains("\"oldStatus\": \"DISABLED\"");
    }

    /** XD-08, XD-09: 3 token đang hiệu lực + 1 đã thu hồi → revokedSessions = 3, mọi token ACTIVE bị thu hồi, token cũ giữ mốc; không token → 0. */
    @Test
    void revokesOnlyActiveRefreshTokens() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 4);
        Timestamp old = Timestamp.from(T0);
        jdbc.update("update identity.refresh_tokens set revoked_at = ? where id = (select id from identity.refresh_tokens "
                + "where user_id = ? limit 1)", old, id);
        UUID other = user("other01");
        addRefreshTokens(other, 2);
        UUID none = user("none01");

        Response r = del(id);

        assertThat(json(r).path("data").path("revokedSessions").asInt()).isEqualTo(3);
        assertThat(activeRefreshTokens(id)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_tokens where user_id = ? and revoked_at = ?",
                Integer.class, id, old)).isEqualTo(1);
        assertThat(activeRefreshTokens(other)).isEqualTo(2);
        assertThat(json(del(none)).path("data").path("revokedSessions").asInt()).isZero();
    }

    /** XD-10: user_roles giữ nguyên (số bản ghi, vai trò, không deleted_at); roles và quyền không đổi. */
    @Test
    void keepsRoleAssociations() throws Exception {
        UUID id = user("multi01");
        assign(id, "CUSTOMER");
        assign(id, "STAFF");

        assertThat(del(id).status()).isEqualTo(200);

        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where user_id = ? and deleted_at is null",
                Integer.class, id)).isEqualTo(2);
        assertThat(jdbc.queryForList("select r.code from identity.user_roles ur join identity.roles r on r.id = ur.role_id "
                + "where ur.user_id = ? order by r.code", String.class, id)).containsExactly("CUSTOMER", "STAFF");
        assertThat(jdbc.queryForObject("select count(*) from identity.roles where deleted_at is null", Integer.class)).isEqualTo(3);
    }

    /** XD-11, XD-35: đúng một sự kiện ACCOUNT_DELETED với user_id = đích, actor = người gọi, SUCCESS, metadata đủ khóa, không email/username/token. */
    @Test
    void writesExactlyOneAccountDeletedEvent() throws Exception {
        UUID id = user("customer01");
        addRefreshTokens(id, 2);

        Response r = del(id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(totalEvents()).isEqualTo(1);
        Map<String, Object> e = events(id).get(0);
        assertThat(e.get("event_type")).isEqualTo("ACCOUNT_DELETED");
        assertThat(e.get("result")).isEqualTo("SUCCESS");
        assertThat(e.get("user_id")).isEqualTo(id);
        assertThat(e.get("actor_user_id")).isEqualTo(adminId);
        JsonNode meta = JSON.readTree((String) e.get("metadata"));
        assertThat(meta.path("source").asText()).isEqualTo("ADMIN_MANUAL");
        assertThat(meta.path("oldStatus").asText()).isEqualTo("ACTIVE");
        assertThat(Instant.parse(meta.path("deletedAt").asText())).isEqualTo(deletedAt(id));
        assertThat(meta.path("revokedSessions").asInt()).isEqualTo(2);
        String text = e.get("metadata").toString();
        assertThat(text).doesNotContain("customer01").doesNotContain("example.com").doesNotContainIgnoringCase("token")
                .doesNotContainIgnoringCase("password").doesNotContain("hash");
    }

    // ---------- từ chối nghiệp vụ (XD-04..06, 19..21, 26) ----------

    /** XD-04: đã xóa mềm → 404 USER_NOT_FOUND, không thêm sự kiện, deleted_at giữ nguyên. */
    @Test
    void deletingTwiceIs404() throws Exception {
        UUID id = user("target01");
        assertThat(del(id).status()).isEqualTo(200);
        Instant first = deletedAt(id);

        assertError(del(id), 404, ErrorCode.USER_NOT_FOUND);

        assertThat(deletedAt(id)).isEqualTo(first);
        assertThat(deletedEvents()).isEqualTo(1);
    }

    /** XD-20: UUID hợp lệ không tồn tại → 404; XD-19: sai định dạng → 400 INVALID_UUID không echo. */
    @Test
    void unknownAndMalformedIds() throws Exception {
        assertError(del(UUID.randomUUID()), 404, ErrorCode.USER_NOT_FOUND);
        for (String bad : new String[] {"abc", "marker-secret-id", "550e8400-e29b-41d4-a716-44665544000", "550e8400e29b41d4a716446655440000x"}) {
            Response r = del(bad);
            assertError(r, 400, ErrorCode.INVALID_UUID);
            assertThat(r.body()).doesNotContain(bad);
        }
        assertThat(totalEvents()).isZero();
    }

    /** XD-05: sub = id → 403 SELF_DELETE_NOT_ALLOWED, không đổi dữ liệu, token còn nguyên. */
    @Test
    void selfDeleteIsForbidden() throws Exception {
        addRefreshTokens(adminId, 2);
        Map<String, Object> before = row(adminId);

        assertError(del(adminId), 403, ErrorCode.SELF_DELETE_NOT_ALLOWED);

        assertThat(row(adminId)).isEqualTo(before);
        assertThat(activeRefreshTokens(adminId)).isEqualTo(2);
        assertThat(totalEvents()).isZero();
    }

    /** XD-21: sub = id đã xóa mềm → 404 (404 đến trước tự xóa). */
    @Test
    void notFoundComesBeforeSelfDelete() throws Exception {
        UUID ghost = insert("ghost01", "ghost01@example.com", "ACTIVE", true);

        assertError(delAs(tokenOf(ghost), ghost), 404, ErrorCode.USER_NOT_FOUND);
    }

    /** XD-06: đích là ADMIN ACTIVE cuối cùng (người gọi là user khác có user:delete) → 409, không đổi, không thu hồi token, không sự kiện. */
    @Test
    void lastActiveAdminIsProtected() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId); // người gọi không còn là ADMIN
        UUID last = admin("only_admin");
        addRefreshTokens(last, 2);
        Map<String, Object> before = row(last);

        assertError(del(last), 409, ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);

        assertThat(row(last)).isEqualTo(before);
        assertThat(activeRefreshTokens(last)).isEqualTo(2);
        assertThat(totalEvents()).isZero();
        assertThat(activeAdmins()).isEqualTo(1);
    }

    /** XD-24: hai ADMIN, A xóa B → 200, còn A; sau đó A không tự xóa được và ADMIN cuối không bị xóa bởi người khác. */
    @Test
    void adminCanDeleteAnotherAdminWhenOneRemains() throws Exception {
        UUID a = adminId;
        UUID b = admin("admin_b");

        assertThat(del(b).status()).isEqualTo(200);

        assertThat(activeAdmins()).isEqualTo(1);
        assertThat(deletedAt(b)).isNotNull();
        assertThat(deletedAt(a)).isNull();
    }

    // ---------- xác thực, phân quyền (XD-17, 18, 32, 33, 37) ----------

    /** XD-17: không token, lược đồ sai, token rác, hết hạn, sai loại → 401 đúng mã; dữ liệu không đổi. */
    @Test
    void tokenProblemsAre401() throws Exception {
        UUID id = user("target01");
        Map<String, Object> before = row(id);

        assertError(RealHttp.send(port, "DELETE", USERS + id, Map.of(), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(RealHttp.send(port, "DELETE", USERS + id, Map.of("Authorization", "Basic abc"), null), 401,
                ErrorCode.MISSING_ACCESS_TOKEN);
        for (String bad : new String[] {"garbage", "a.b.c", adminToken + "x"}) {
            assertError(delAs(bad, id), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        }
        assertError(delAs("A".repeat(43), id), 401, ErrorCode.UNSUPPORTED_TOKEN_TYPE);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertError(delAs(adminToken, id), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);

        assertThat(row(id)).isEqualTo(before);
        assertThat(totalEvents()).isZero();
    }

    /** XD-18: CUSTOMER / chỉ user:read / chỉ user:update → 403 FORBIDDEN cho cả id thật, id lạ và id sai dạng (403 trước 400/404); dữ liệu không đổi. */
    @Test
    void withoutUserDeleteIs403BeforeAnyIdCheck() throws Exception {
        UUID id = user("target01");
        List<String> tokens = List.of(jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value(),
                jwtTokens.issue(UUID.randomUUID(), List.of("ADMIN"), List.of("user:read")).value(),
                jwtTokens.issue(UUID.randomUUID(), List.of("ADMIN"), List.of("user:update")).value(),
                jwtTokens.issue(UUID.randomUUID(), List.of("ADMIN"), List.of("user:read", "user:update")).value());

        for (String token : tokens) {
            assertError(delAs(token, id), 403, ErrorCode.FORBIDDEN);
            assertError(delAs(token, UUID.randomUUID()), 403, ErrorCode.FORBIDDEN);
            assertError(delAs(token, "abc"), 403, ErrorCode.FORBIDDEN);
        }

        assertThat(deletedAt(id)).isNull();
        assertThat(totalEvents()).isZero();
    }

    /** XD-32: thiếu X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID đến trước 401, dữ liệu không đổi. */
    @Test
    void missingClientMessageIdIs400BeforeAuth() throws Exception {
        UUID id = user("target01");

        Response noToken = RealHttp.sendExact(port, "DELETE", USERS + id, Map.of(), null);
        Response withToken = RealHttp.sendExact(port, "DELETE", USERS + id, bearer(adminToken), null);

        for (Response r : new Response[] {noToken, withToken}) {
            assertThat(r.status()).isEqualTo(400);
            assertThat(json(r).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        }
        assertThat(deletedAt(id)).isNull();
    }

    /** XD-33: POST/PUT /users/{id} → 405 (Allow là tập GET, PATCH, DELETE); DELETE /users → 405 Allow GET; thứ tự 401 → 403 → 405. */
    @Test
    void methodsAndPermissionsAreIndependent() throws Exception {
        UUID id = user("target01");
        for (String method : new String[] {"POST", "PUT"}) {
            Response r = RealHttp.send(port, method, USERS + id, bearer(adminToken), "{}");
            assertThat(r.status()).as(method).isEqualTo(405);
            assertThat(Arrays.stream(r.header("Allow").split("\\s*,\\s*")).collect(Collectors.toSet()))
                    .containsExactlyInAnyOrder("GET", "PATCH", "DELETE");
            assertThat(RealHttp.send(port, method, USERS + id, Map.of(), "{}").status()).isEqualTo(401);
            String deleteOnly = jwtTokens.issue(adminId, List.of("ADMIN"), List.of("user:delete")).value();
            assertThat(RealHttp.send(port, method, USERS + id, bearer(deleteOnly), "{}").status()).isEqualTo(403);
        }
        Response collection = RealHttp.send(port, "DELETE", "/api/v1/users", bearer(adminToken), null);
        assertThat(collection.status()).isEqualTo(405);
        assertThat(collection.header("Allow")).isEqualTo("GET");
        assertThat(RealHttp.send(port, "DELETE", "/api/v1/users", Map.of(), null).status()).isEqualTo(401);

        String readUpdateOnly = jwtTokens.issue(adminId, List.of("ADMIN"), List.of("user:read", "user:update")).value();
        assertError(delAs(readUpdateOnly, id), 403, ErrorCode.FORBIDDEN);
        String deleteOnly = jwtTokens.issue(adminId, List.of("ADMIN"), List.of("user:delete")).value();
        assertError(RealHttp.send(port, "GET", USERS + id, bearer(deleteOnly), null), 403, ErrorCode.FORBIDDEN);
        assertThat(delAs(deleteOnly, id).status()).isEqualTo(200);
    }

    /** XD-37: access token của user vừa bị xóa vẫn còn hiệu lực tới exp (ADR 0028, hệ quả được chấp nhận); ghi nhận hành vi. */
    @Test
    void deletedUsersAccessTokenWorksUntilExpiry() throws Exception {
        UUID victim = admin("victim_admin");
        String victimToken = tokenOf(victim);
        assertThat(del(victim).status()).isEqualTo(200);

        assertThat(RealHttp.send(port, "GET", "/api/v1/users", bearer(victimToken), null).status()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertError(RealHttp.send(port, "GET", "/api/v1/users", bearer(victimToken), null), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);
    }

    // ---------- sau khi xóa (XD-15, 16, 22) ----------

    /** XD-15: user đã xóa không có trong danh sách, GET → 404, PATCH → 404. */
    @Test
    void deletedUserIsInvisibleEverywhere() throws Exception {
        UUID id = user("target01");
        assertThat(del(id).status()).isEqualTo(200);

        Response list = RealHttp.send(port, "GET", "/api/v1/users?size=100", bearer(adminToken), null);
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.body()).doesNotContain(id.toString()).doesNotContain("target01");
        assertError(RealHttp.send(port, "GET", USERS + id, bearer(adminToken), null), 404, ErrorCode.USER_NOT_FOUND);
        assertError(patchAs(adminToken, id, "{\"status\":\"ACTIVE\"}"), 404, ErrorCode.USER_NOT_FOUND);
        assertError(patchAs(adminToken, id, "{\"email\":\"zzz@example.com\"}"), 404, ErrorCode.USER_NOT_FOUND);
    }

    /** XD-16: đăng nhập user đã xóa bị từ chối như user không tồn tại (cùng mã/thông điệp); refresh token cũ đã thu hồi. */
    @Test
    void deletedUserCannotLogIn() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 2);
        assertThat(login("target01").status()).isEqualTo(200);
        assertThat(del(id).status()).isEqualTo(200);

        Response deleted = login("target01");
        Response unknown = login("no_such_user");

        assertThat(deleted.status()).isEqualTo(401);
        assertThat(json(deleted).path("error").path("code").asText()).isEqualTo(json(unknown).path("error").path("code").asText());
        assertThat(json(deleted).path("error").path("message").asText())
                .isEqualTo(json(unknown).path("error").path("message").asText());
        assertThat(activeRefreshTokens(id)).isZero();
        assertThat(login("target01@example.com").status()).isEqualTo(401);
    }

    /** XD-22: username/email của user đã xóa không tái dùng: đăng ký mới và PATCH user khác sang giá trị đó → 409. */
    @Test
    void deletedUsernameAndEmailAreNeverReused() throws Exception {
        UUID id = user("burned01");
        UUID other = user("other01");
        assertThat(del(id).status()).isEqualTo(200);

        assertError(patchAs(adminToken, other, "{\"username\":\"burned01\"}"), 409, ErrorCode.USERNAME_ALREADY_EXISTS);
        assertError(patchAs(adminToken, other, "{\"email\":\"BURNED01@example.com\"}"), 409, ErrorCode.EMAIL_ALREADY_EXISTS);
        String body = "{\"username\":\"burned01\",\"email\":\"fresh@example.com\",\"password\":\"StrongPass123\","
                + "\"confirmPassword\":\"StrongPass123\",\"fullName\":\"Nguyễn Văn A\",\"phone\":\"0912345678\"}";
        Response register = RealHttp.send(port, "POST", "/api/v1/auth/register", Map.of("Content-Type", "application/json"), body);
        assertThat(register.status()).isEqualTo(409);
        assertThat(json(register).path("error").path("code").asText()).isEqualTo("USERNAME_ALREADY_EXISTS");
        String body2 = body.replace("burned01\"", "fresh01\"").replace("fresh@example.com", "burned01@example.com");
        assertThat(RealHttp.send(port, "POST", "/api/v1/auth/register", Map.of("Content-Type", "application/json"), body2)
                .status()).isEqualTo(409);
    }

    /** XD-30: body (reason, userId, JSON hỏng) bị bỏ qua: 200 như không body, không echo, đích là id trên đường dẫn. */
    @Test
    void bodyIsIgnored() throws Exception {
        UUID target = user("target01");
        UUID decoy = user("decoy01");

        Response r = RealHttp.send(port, "DELETE", USERS + target, bearer(adminToken),
                "{\"reason\":\"because\",\"userId\":\"" + decoy + "\",\"deletedAt\":\"2020-01-01T00:00:00Z\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body()).doesNotContain("because").doesNotContain(decoy.toString());
        assertThat(deletedAt(target)).isAfter(T0);
        assertThat(deletedAt(decoy)).isNull();
        UUID t2 = user("target02");
        assertThat(RealHttp.send(port, "DELETE", USERS + t2, bearer(adminToken), "{not json").status()).isEqualTo(200);
        assertThat(deletedAt(t2)).isNotNull();
    }

    // ---------- đua ghi thật (XD-14, 23, 25, 38) ----------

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
     * Rào ép hai luồng cùng dừng ở một điểm rồi mới đi tiếp (đan xen có chủ đích). Mỗi luồng chỉ bị chặn ở lần đầu tới rào;
     * quá hạn thì cứ chạy tiếp. Repository của Spring Data là proxy nên không gọi {@code callRealMethod} được: câu trả lời
     * giả lập tự tính kết quả bằng JDBC rồi mới qua rào.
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

    /** Spy kiểm tra trước (không khóa) qua rào: cả hai request cùng thấy user "còn tồn tại" rồi mới tranh khóa dòng. */
    private void gatePrecheck(Gate gate) {
        doAnswer(inv -> {
            UUID target = inv.getArgument(0);
            boolean exists = jdbc.queryForObject("select exists (select 1 from identity.users where id = ? and deleted_at is null)",
                    Boolean.class, target);
            gate.pass();
            return exists ? Optional.of(mock(User.class)) : Optional.empty();
        }).when(userRepository).findByIdAndDeletedAtIsNull(any());
    }

    /** XD-14 (đua có chủ đích): hai request xóa cùng user, rào ép cả hai cùng qua bước kiểm trước rồi mới tranh khóa dòng → đúng một 200 và một 404, đúng một sự kiện, revokedSessions tổng đúng. */
    @Test
    void twoDeletesOfSameUserBothPassPrecheck() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 5);
        Gate gate = new Gate();
        gatePrecheck(gate);

        List<Response> results = runConcurrently(List.<Callable<Response>>of(() -> del(id),
                () -> delAs(tokenOf(admin("second_admin")), id)));

        assertThat(results.stream().map(Response::status).sorted().toList()).containsExactly(200, 404);
        Response ok = results.stream().filter(r -> r.status() == 200).findFirst().orElseThrow();
        Response lost = results.stream().filter(r -> r.status() == 404).findFirst().orElseThrow();
        assertThat(json(ok).path("data").path("revokedSessions").asInt()).isEqualTo(5);
        assertError(lost, 404, ErrorCode.USER_NOT_FOUND);
        assertThat(deletedEvents()).isEqualTo(1);
        assertThat(activeRefreshTokens(id)).isZero();
    }

    /** XD-14 (đua tự nhiên): lặp nhiều vòng hai và bốn request xóa cùng user không rào; luôn đúng một 200, còn lại 404, một sự kiện, không 500. */
    @Test
    void concurrentDeletesRepeatedly() throws Exception {
        for (int i = 0; i < 12; i++) {
            UUID id = user("racer" + i);
            addRefreshTokens(id, 3);
            int before = deletedEvents();
            int n = i % 2 == 0 ? 2 : 4;
            List<Callable<Response>> jobs = new ArrayList<>();
            for (int k = 0; k < n; k++) {
                jobs.add(() -> del(id));
            }

            List<Response> results = runConcurrently(jobs);

            assertThat(results.stream().filter(r -> r.status() == 200)).as("vòng " + i).hasSize(1);
            assertThat(results.stream().filter(r -> r.status() == 404)).as("vòng " + i).hasSize(n - 1);
            assertThat(results.stream().filter(r -> r.status() == 200).map(r -> {
                try {
                    return json(r).path("data").path("revokedSessions").asInt();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).toList()).containsExactly(3);
            assertThat(deletedEvents() - before).isEqualTo(1);
            assertThat(activeRefreshTokens(id)).isZero();
        }
    }

    /**
     * XD-23 (đua có chủ đích): hai ADMIN ACTIVE A, B là tất cả; cùng lúc A xóa B và B xóa A. Rào ép CẢ HAI đã khóa dòng đích của
     * mình và cùng tới ngay trước bước khóa bất biến; chỉ khóa advisory dùng chung mới tuần tự hóa được. Đúng một 200 và một
     * 409 LAST_ACTIVE_ADMIN_PROTECTED (hoặc 404 nếu bên kia đã bị xóa trước khi kiểm), còn đúng 1 ADMIN ACTIVE, một sự kiện.
     */
    @Test
    void twoAdminsDeletingEachOtherNeverLeavesZeroAdmins() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId);
        UUID a = admin("admin_a");
        UUID b = admin("admin_b");
        Gate gate = new Gate();
        doAnswer(inv -> {
            gate.pass();
            return effectiveRoles(inv.getArgument(0));
        }).when(roleRepository).findEffectiveCodesByUserId(any());

        List<Response> results = runConcurrently(List.<Callable<Response>>of(() -> delAs(tokenOf(a), b), () -> delAs(tokenOf(b), a)));

        assertThat(results.stream().map(Response::status).sorted().toList()).containsExactly(200, 409);
        Response loser = results.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
        assertError(loser, 409, ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
        assertThat(activeAdmins()).isEqualTo(1);
        assertThat(deletedEvents()).isEqualTo(1);
    }

    /** XD-23 (đua tự nhiên): lặp nhiều vòng hai ADMIN xóa nhau không rào; bất biến "còn ≥ 1 ADMIN ACTIVE" luôn đúng, không 500. */
    @Test
    void twoAdminsDeletingEachOtherRepeatedly() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId);
        for (int i = 0; i < 12; i++) {
            UUID a = admin("loop_a" + i);
            UUID b = admin("loop_b" + i);

            List<Response> results = runConcurrently(List.<Callable<Response>>of(() -> delAs(tokenOf(a), b), () -> delAs(tokenOf(b), a)));

            assertThat(results.stream().map(Response::status).sorted().toList()).as("vòng " + i).containsExactly(200, 409);
            assertThat(activeAdmins()).as("vòng " + i).isEqualTo(1);
            jdbc.update("delete from identity.user_roles where user_id in (?, ?)", a, b);
            jdbc.update("update identity.users set status = 'DISABLED' where id in (?, ?)", a, b);
        }
    }

    /** Ba ADMIN ACTIVE, hai request đồng thời xóa hai người khác nhau (người thứ ba gọi): luôn còn ít nhất 1 ADMIN ACTIVE; người cuối không xóa được. */
    @Test
    void twoConcurrentDeletesAmongThreeAdminsKeepOne() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId);
        UUID a = admin("tri_a");
        UUID b = admin("tri_b");
        UUID c = admin("tri_c");

        List<Response> results = runConcurrently(List.<Callable<Response>>of(() -> delAs(tokenOf(a), b), () -> delAs(tokenOf(a), c)));

        assertThat(results).allMatch(r -> r.status() == 200);
        assertThat(activeAdmins()).isEqualTo(1);
        assertError(delAs(tokenOf(b), a), 409, ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
        assertThat(activeAdmins()).isEqualTo(1);
    }

    /**
     * XD-25: hai ADMIN A, B; người thứ ba C (không ADMIN, có user:delete và user:update) đồng thời xóa A và khóa B. Bất biến giữ:
     * sau cùng luôn còn ≥ 1 ADMIN ACTIVE; đúng một trong hai thành công (bên kia 409), không 500. Lặp nhiều vòng, rào ép đan xen ở vòng đầu.
     */
    @Test
    void deleteAndLockByDifferentCallersKeepInvariant() throws Exception {
        jdbc.update("delete from identity.user_roles where user_id = ?", adminId);
        UUID c = user("caller_c");
        for (int i = 0; i < 12; i++) {
            UUID a = admin("dl_a" + i);
            UUID b = admin("dl_b" + i);
            Gate gate = new Gate();
            if (i == 0) {
                doAnswer(inv -> {
                    gate.pass();
                    return effectiveRoles(inv.getArgument(0));
                }).when(roleRepository).findEffectiveCodesByUserId(any());
            }

            List<Response> results = runConcurrently(List.<Callable<Response>>of(() -> delAs(tokenOf(c), a),
                    () -> patchAs(tokenOf(c), b, "{\"status\":\"LOCKED\"}")));

            assertThat(results.stream().map(Response::status).sorted().toList()).as("vòng " + i).containsExactly(200, 409);
            assertThat(activeAdmins()).as("vòng " + i).isEqualTo(1);
            reset(roleRepository);
            jdbc.update("delete from identity.user_roles where user_id in (?, ?)", a, b);
            jdbc.update("update identity.users set status = 'DISABLED' where id in (?, ?)", a, b);
        }
    }

    /**
     * XD-38 (lost update, đan xen có chủ đích): DELETE và PATCH đổi email cùng một user; rào ép cả hai cùng qua bước kiểm trước.
     * Kết quả nhất quán: DELETE luôn 200; PATCH hoặc 200 (thắng trước, email mới được ghi rồi bị xóa) hoặc 404 (thua); không
     * 500; đúng 1 sự kiện xóa; user cuối cùng đã xóa mềm và không có thay đổi nào "sống lại" (deleted_at vẫn đặt).
     */
    @Test
    void deleteAndPatchEmailConcurrentlyIsConsistent() throws Exception {
        for (int i = 0; i < 10; i++) {
            UUID id = user("lost" + i);
            addRefreshTokens(id, 2);
            Gate gate = new Gate();
            if (i % 2 == 0) {
                gatePrecheck(gate);
            }
            String newEmail = "changed" + i + "@example.com";

            List<Response> results = runConcurrently(List.<Callable<Response>>of(() -> del(id),
                    () -> patchAs(tokenOf(adminId), id, "{\"email\":\"" + newEmail + "\"}")));

            reset(userRepository);
            assertThat(results.get(0).status()).as("DELETE vòng " + i).isEqualTo(200);
            assertThat(results.get(1).status()).as("PATCH vòng " + i).isIn(200, 404);
            assertThat(deletedAt(id)).isNotNull();
            assertThat(events(id).stream().filter(e -> "ACCOUNT_DELETED".equals(e.get("event_type")))).hasSize(1);
            Object email = row(id).get("email");
            if (results.get(1).status() == 200) {
                assertThat(email).isEqualTo(newEmail);
                assertThat(events(id).stream().map(e -> e.get("event_type")).toList()).containsExactly("EMAIL_CHANGED", "ACCOUNT_DELETED");
            } else {
                assertThat(email).isEqualTo("lost" + i + "@example.com");
                assertThat(events(id).stream().map(e -> e.get("event_type")).toList()).containsExactly("ACCOUNT_DELETED");
            }
            assertThat(activeRefreshTokens(id)).isZero();
        }
    }

    /** XD-38: PATCH đổi trạng thái (khóa, thu hồi token) cùng lúc với DELETE: không 500, không đếm trùng token, đúng 1 sự kiện xóa. */
    @Test
    void deleteAndPatchStatusConcurrentlyDoesNotDoubleCountTokens() throws Exception {
        for (int i = 0; i < 10; i++) {
            UUID id = user("lockrace" + i);
            addRefreshTokens(id, 4);

            List<Response> results = runConcurrently(List.<Callable<Response>>of(() -> del(id),
                    () -> patchAs(tokenOf(adminId), id, "{\"status\":\"LOCKED\"}")));

            assertThat(results.get(0).status()).isEqualTo(200);
            assertThat(results.get(1).status()).isIn(200, 404);
            int deleteRevoked = json(results.get(0)).path("data").path("revokedSessions").asInt();
            int patchRevoked = results.get(1).status() == 200 ? json(results.get(1)).path("data").path("revokedSessions").asInt() : 0;
            assertThat(deleteRevoked + patchRevoked).as("vòng " + i).isEqualTo(4);
            assertThat(deletedEvents()).isEqualTo(i + 1);
        }
    }

    // ---------- rollback (XD-13), hạ tầng (XD-34) ----------

    /** XD-13: ghi sự kiện bảo mật lỗi → rollback toàn bộ: deleted_at NULL, updated_at cũ, token nguyên, 0 sự kiện; không 200 (500 dạng bao). */
    @Test
    void eventWriteFailureRollsEverythingBack() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 2);
        Map<String, Object> before = row(id);
        doThrow(new IllegalStateException("boom: secret detail")).when(eventRepository).save(any());

        Response r = del(id);

        assertError(r, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(r.body()).doesNotContain("boom").doesNotContain("secret");
        assertThat(row(id)).isEqualTo(before);
        assertThat(deletedAt(id)).isNull();
        assertThat(activeRefreshTokens(id)).isEqualTo(2);
        assertThat(totalEvents()).isZero();
        reset(eventRepository);
        assertThat(del(id).status()).isEqualTo(200);
        assertThat(deletedEvents()).isEqualTo(1);
    }

    /** XD-13: thu hồi refresh token lỗi → rollback: dòng user (đã UPDATE) trở lại như cũ, token nguyên, không sự kiện. */
    @Test
    void tokenRevocationFailureRollsEverythingBack() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 2);
        Map<String, Object> before = row(id);
        doThrow(new IllegalStateException("revoke failed")).when(tokenRepository).revokeActiveReturningFamilies(any(), any());

        Response r = del(id);

        assertError(r, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(row(id)).isEqualTo(before);
        assertThat(deletedAt(id)).isNull();
        assertThat(activeRefreshTokens(id)).isEqualTo(2);
        assertThat(totalEvents()).isZero();
        reset(tokenRepository);
        assertThat(json(del(id)).path("data").path("revokedSessions").asInt()).isEqualTo(2);
    }

    /** XD-13 (khóa dòng): lỗi ngay ở lệnh UPDATE xóa mềm → rollback, không thu hồi token, không sự kiện. */
    @Test
    void softDeleteStatementFailureRollsEverythingBack() throws Exception {
        UUID id = user("target01");
        addRefreshTokens(id, 2);
        Map<String, Object> before = row(id);
        doThrow(new IllegalStateException("update failed")).when(userRepository).softDelete(any(), any());

        assertError(del(id), 500, ErrorCode.INTERNAL_SERVER_ERROR);

        assertThat(row(id)).isEqualTo(before);
        assertThat(activeRefreshTokens(id)).isEqualTo(2);
        assertThat(totalEvents()).isZero();
    }

    /** XD-34: DB tạm thời lỗi → 503 SERVICE_UNAVAILABLE không lộ chi tiết (cả ở bước kiểm trước lẫn bước ghi); lỗi khác → 500; hết lỗi chạy lại bình thường. */
    @Test
    void databaseFailuresAre503Or500() throws Exception {
        UUID id = user("target01");

        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host")).when(userRepository)
                .findByIdAndDeletedAtIsNull(any());
        Response precheck = del(id);
        assertError(precheck, 503, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(precheck.body()).doesNotContain("secret-host");
        reset(userRepository);

        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host")).when(userRepository).findByIdForUpdate(any());
        Response unavailable = del(id);
        assertError(unavailable, 503, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(unavailable.body()).doesNotContain("secret-host");
        assertThat(logs.allText()).doesNotContain("secret-host");

        doThrow(new IllegalStateException("boom")).when(userRepository).findByIdForUpdate(any());
        assertError(del(id), 500, ErrorCode.INTERNAL_SERVER_ERROR);

        reset(userRepository);
        assertThat(del(id).status()).isEqualTo(200);
    }

    // ---------- log, rò rỉ (XD-31, 35) ----------

    /** XD-35: log không chứa token, Authorization, mật khẩu, bản băm, email hay username; MDC userId có mặt. */
    @Test
    void logsAreClean() throws Exception {
        UUID id = user("customer01");
        addRefreshTokens(id, 1);
        String forbidden = jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value();

        assertThat(del(id).status()).isEqualTo(200);
        assertThat(del(id).status()).isEqualTo(404);
        assertThat(delAs(forbidden, id).status()).isEqualTo(403);
        assertThat(del(adminId).status()).isEqualTo(403);
        assertThat(del("marker-secret-id").status()).isEqualTo(400);

        String text = logs.allText();
        assertThat(text).doesNotContain(adminToken).doesNotContain(forbidden).doesNotContain(adminToken.split("\\.")[1])
                .doesNotContainIgnoringCase("Bearer ").doesNotContain("Authorization").doesNotContain(PASSWORD)
                .doesNotContain("$2a$").doesNotContain("@example.com").doesNotContain("customer01").doesNotContain("caller_admin");
        String audit = jdbc.queryForList("select metadata::text from identity.user_security_events", String.class).toString();
        assertThat(audit).doesNotContain(PASSWORD).doesNotContain("$2a$").doesNotContainIgnoringCase("password")
                .doesNotContain("hash").doesNotContain("@example.com");
        assertThat(logs.entries().stream().filter(e -> e.context().get("userId") != null)).isNotEmpty();
    }

    // ---------- tiện ích đăng nhập ----------

    private Response login(String identifier) throws Exception {
        String body = CaptchaTestSupport.loginJson(port, captchaAnswers, identifier, PASSWORD);
        return RealHttp.send(port, "POST", "/api/v1/auth/login", Map.of("Content-Type", "application/json"), body);
    }
}
