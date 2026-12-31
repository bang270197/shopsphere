package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.repository.PermissionRepository;
import com.shopsphere.identity.repository.RolePermissionRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.CaptchaTestSupport;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
 * Test tích hợp thật cho {@code GET /api/v1/roles} (ticket 0043, ADR 0029): ứng dụng đầy đủ + Postgres 16 thật + HTTP thật
 * ({@link RealHttp}, luôn gửi {@code X-Client-Message-Id} hợp lệ trừ khi dùng {@code sendExact}). Token phát bằng
 * {@link JwtTokenService} (quyền kiểm bằng claim {@code perms}, không tra DB), riêng XR-22 đăng nhập thật. Phủ XR-01..11,
 * 13..20, 22, 23; XR-12 hoãn (0036), XR-21 ở {@code RoleReadMigrationTest}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(RoleListApiIntegrationTest.TestClockConfig.class)
class RoleListApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Thay đồng hồ ứng dụng bằng {@link MutableClock} (bắt buộc để dùng chung ngữ cảnh với các test tích hợp khác). */
    @TestConfiguration
    static class TestClockConfig {

        /** Đồng hồ có thể tua, được ưu tiên hơn đồng hồ hệ thống. */
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    private static final String ROLES = "/api/v1/roles";
    private static final String PASSWORD = "StrongPass123";
    private static final Instant T0 = Instant.parse("2026-12-20T08:30:00Z");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> FIELDS = List.of("id", "code", "name", "description", "isSystem", "isAssignable",
            "createdAt", "updatedAt");

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired RecordingCaptchaAnswerGenerator answers;
    @Autowired MutableClock clock;
    @Autowired JwtTokenService jwtTokens;
    @LocalServerPort int port;
    @MockitoSpyBean RoleRepository roleRepository;
    @MockitoSpyBean PermissionRepository permissionRepository;
    @MockitoSpyBean RolePermissionRepository rolePermissionRepository;

    private LogCapture logs;

    /** Dọn dữ liệu, trả đồng hồ về giờ thật, bắt log và xóa lịch sử gọi của các spy. */
    @BeforeEach
    void setUp() {
        wipe();
        clock.useSystemTime();
        logs = new LogCapture();
        clearInvocations(roleRepository, permissionRepository, rolePermissionRepository);
    }

    /** Gỡ bộ bắt log, gỡ spy, trả đồng hồ và dọn dữ liệu. */
    @AfterEach
    void tearDown() {
        logs.close();
        reset(roleRepository, permissionRepository, rolePermissionRepository);
        clock.useSystemTime();
        wipe();
    }

    /** Xóa user, vai trò tùy chỉnh do test tạo và khôi phục vai trò hệ thống bị xóa mềm. */
    private void wipe() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
        jdbc.update("delete from identity.role_permissions where role_id in (select id from identity.roles where is_system = false)");
        jdbc.update("delete from identity.roles where is_system = false");
        jdbc.update("update identity.roles set deleted_at = null where deleted_at is not null");
    }

    // ---------- helpers ----------

    private String token(String... perms) {
        return jwtTokens.issue(UUID.randomUUID(), List.of("X"), List.of(perms)).value();
    }

    private String adminToken() {
        return token("role:read", "role:manage");
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return h;
    }

    private Response list() throws Exception {
        return RealHttp.send(port, "GET", ROLES, bearer(adminToken()), null);
    }

    private static JsonNode json(Response r) throws Exception {
        return JSON.readTree(r.body());
    }

    private static List<String> codes(Response r) throws Exception {
        List<String> out = new ArrayList<>();
        json(r).path("data").forEach(n -> out.add(n.path("code").asText()));
        return out;
    }

    private void insertRole(String code, String description, boolean system, boolean assignable, Instant createdAt) {
        jdbc.update("insert into identity.roles (code, name, description, is_system, is_assignable, created_at, updated_at) "
                + "values (?, ?, ?, ?, ?, ?, ?)", code, "Tên " + code, description, system, assignable,
                Timestamp.from(createdAt), Timestamp.from(createdAt.plusSeconds(60)));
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
        assertThat(r.body()).doesNotContain("Bearer").doesNotContain("Exception").doesNotContain("at com.")
                .doesNotContain("select ").doesNotContain("SQL");
    }

    // ---------- 200 (XR-01, 09, 10, 11, 13..16) ----------

    /** XR-01, 13, 15, 16: ADMIN nhận 200 và ba role seed theo created_at, code; đúng tám khóa, giá trị khớp DB (isAssignable của ADMIN là true), UTC, no-store. */
    @Test
    void adminGetsSeedRolesWithContractFields() throws Exception {
        Response r = list();

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        JsonNode j = json(r);
        assertThat(j.fieldNames().next()).isEqualTo("success");
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        assertThat(j.path("data").isArray()).isTrue();
        List<String> expected = jdbc.queryForList("select code from identity.roles order by created_at asc, code asc", String.class);
        assertThat(codes(r)).containsExactlyElementsOf(expected).containsExactlyInAnyOrder("ADMIN", "CUSTOMER", "STAFF");
        for (JsonNode item : j.path("data")) {
            List<String> names = new ArrayList<>();
            item.fieldNames().forEachRemaining(names::add);
            assertThat(names).containsExactlyInAnyOrderElementsOf(FIELDS);
            Map<String, Object> row = jdbc.queryForMap("select id, name, description, is_system, is_assignable, created_at, updated_at "
                    + "from identity.roles where code = ?", item.path("code").asText());
            assertThat(item.path("id").asText()).isEqualTo(row.get("id").toString());
            assertThat(item.path("name").asText()).isEqualTo(row.get("name"));
            assertThat(item.path("description").asText()).isEqualTo(row.get("description"));
            assertThat(item.path("isSystem").asBoolean()).isEqualTo(row.get("is_system"));
            assertThat(item.path("isSystem").asBoolean()).isTrue();
            assertThat(item.path("isAssignable").asBoolean()).isEqualTo(row.get("is_assignable"));
            assertThat(item.path("createdAt").asText()).endsWith("Z");
            assertThat(Instant.parse(item.path("createdAt").asText()))
                    .isEqualTo(((java.sql.Timestamp) row.get("created_at")).toInstant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
            assertThat(item.path("updatedAt").asText()).endsWith("Z");
        }
        assertThat(j.path("data").findValuesAsText("code")).contains("ADMIN");
        JsonNode admin = null;
        for (JsonNode n : j.path("data")) {
            if ("ADMIN".equals(n.path("code").asText())) {
                admin = n;
            }
        }
        assertThat(admin.path("isAssignable").asBoolean()).as("ADR 0029 điểm 4: trả đúng DB, seed V2 là true").isTrue();
        assertThat(r.body()).doesNotContain("permissions").doesNotContain("deletedAt").doesNotContain("deleted_at")
                .doesNotContain("version").doesNotContain("\"system\"").doesNotContain("\"assignable\"");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
    }

    /** XR-09, 14: thêm custom role (description null) → trả cả system và custom, isSystem đúng, description null tường minh. */
    @Test
    void customRolesAreIncludedWithNullDescription() throws Exception {
        insertRole("SUPPORT", null, false, false, T0.plusSeconds(1000));
        insertRole("AUDITOR", "Kiểm toán", false, true, T0.plusSeconds(2000));

        Response r = list();

        assertThat(r.status()).isEqualTo(200);
        assertThat(codes(r)).hasSize(5).contains("ADMIN", "CUSTOMER", "STAFF", "SUPPORT", "AUDITOR");
        for (JsonNode n : json(r).path("data")) {
            boolean custom = List.of("SUPPORT", "AUDITOR").contains(n.path("code").asText());
            assertThat(n.path("isSystem").asBoolean()).isEqualTo(!custom);
            if ("SUPPORT".equals(n.path("code").asText())) {
                assertThat(n.has("description")).isTrue();
                assertThat(n.path("description").isNull()).isTrue();
                assertThat(n.path("isAssignable").asBoolean()).isFalse();
                assertThat(n.path("createdAt").asText()).isEqualTo("2026-12-20T08:46:40Z");
                assertThat(n.path("updatedAt").asText()).isEqualTo("2026-12-20T08:47:40Z");
            }
        }
    }

    /** XR-10: role xóa mềm không có trong kết quả (và không lộ deletedAt). */
    @Test
    void softDeletedRoleIsExcluded() throws Exception {
        insertRole("OLDROLE", "Cũ", false, true, T0);
        jdbc.update("update identity.roles set deleted_at = now() where code in ('OLDROLE', 'STAFF')");

        Response r = list();

        assertThat(r.status()).isEqualTo(200);
        assertThat(codes(r)).containsExactlyInAnyOrder("ADMIN", "CUSTOMER").doesNotContain("OLDROLE", "STAFF");
    }

    /** XR-08: xóa mềm hết role → 200 và data là mảng rỗng (không 404). */
    @Test
    void noRolesReturnsEmptyArray() throws Exception {
        jdbc.update("update identity.roles set deleted_at = now()");

        Response r = list();

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("success").asBoolean()).isTrue();
        assertThat(json(r).path("data").isArray()).isTrue();
        assertThat(json(r).path("data")).isEmpty();
        assertThat(r.body()).contains("\"data\":[]");
    }

    /** XR-11: nhiều role cùng created_at → thứ tự tiếp theo là code ASC; created_at sớm hơn đứng trước dù code lớn. */
    @Test
    void ordersByCreatedAtThenCode() throws Exception {
        jdbc.update("update identity.roles set deleted_at = now()");
        insertRole("ZED", null, false, true, T0);
        insertRole("ALPHA", null, false, true, T0);
        insertRole("MID", null, false, true, T0);
        insertRole("EARLY_Z", null, false, true, T0.minusSeconds(10));
        insertRole("LATE_A", null, false, true, T0.plusSeconds(10));

        Response r = list();

        assertThat(codes(r)).containsExactly("EARLY_Z", "ALPHA", "MID", "ZED", "LATE_A");
    }

    /** XR-15: timestamp, createdAt, updatedAt đều ISO-8601 UTC có hậu tố Z, parse được. */
    @Test
    void timesAreIsoUtc() throws Exception {
        insertRole("TZ", null, false, true, T0);

        JsonNode j = json(list());

        assertThat(Instant.parse(j.path("timestamp").asText())).isNotNull();
        for (JsonNode n : j.path("data")) {
            assertThat(n.path("createdAt").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
            assertThat(n.path("updatedAt").asText()).endsWith("Z");
        }
    }

    // ---------- 401, 403, 400 (XR-02..07, 16, 17, 18) ----------

    /** XR-05, 06, 07: không token, token hết hạn, sai chữ ký/rác, sai loại → 401 đúng mã, no-store, không lộ gì. */
    @Test
    void tokenProblemsAre401() throws Exception {
        assertError(RealHttp.send(port, "GET", ROLES, Map.of(), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(RealHttp.send(port, "GET", ROLES, Map.of("Authorization", "Basic abc"), null), 401,
                ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(RealHttp.send(port, "GET", ROLES, bearer("abc.def.ghi"), null), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        String good = adminToken();
        String tampered = good.substring(0, good.length() - 4) + (good.endsWith("AAAA") ? "BBBB" : "AAAA");
        assertError(RealHttp.send(port, "GET", ROLES, bearer(tampered), null), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        clock.set(Instant.now().plusSeconds(3600));
        assertError(RealHttp.send(port, "GET", ROLES, bearer(good), null), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);
    }

    /** XR-02, 03, 04, 16: token không có role:read (perms rỗng, quyền khác, chỉ role:manage, STAFF/CUSTOMER thật) → 403 FORBIDDEN, no-store. */
    @Test
    void withoutRoleReadIs403() throws Exception {
        for (String token : List.of(token(), token("role:manage"), token("user:read", "user:update", "user:delete"),
                token("product:read", "order:read", "order:update"), token("product:read", "order:create", "order:read_own"))) {
            assertError(RealHttp.send(port, "GET", ROLES, bearer(token), null), 403, ErrorCode.FORBIDDEN);
        }
    }

    /** XR-17: thiếu hoặc sai X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID đến trước cả 401 và 403. */
    @Test
    void clientMessageIdIsCheckedFirst() throws Exception {
        for (Map<String, String> headers : List.of(Map.<String, String>of(), bearer(adminToken()), bearer(token()))) {
            Response r = RealHttp.sendExact(port, "GET", ROLES, headers, null);
            assertThat(r.status()).isEqualTo(400);
            assertThat(json(r).path("error").path("code").asText()).isEqualTo(ErrorCode.CLIENT_MESSAGE_ID_INVALID.getCode());
        }
        Map<String, String> bad = bearer(adminToken());
        bad.put("X-Client-Message-Id", "not-valid");
        assertThat(RealHttp.sendExact(port, "GET", ROLES, bad, null).status()).isEqualTo(400);
    }

    /** XR-18: 401, 403, 400 và 405 không truy vấn bảng roles; 200 truy vấn đúng một lần. */
    @Test
    void rolesAreQueriedOnlyAfterAuthorization() throws Exception {
        RealHttp.send(port, "GET", ROLES, Map.of(), null);
        RealHttp.send(port, "GET", ROLES, bearer("abc.def.ghi"), null);
        RealHttp.send(port, "GET", ROLES, bearer(token("role:manage")), null);
        RealHttp.sendExact(port, "GET", ROLES, bearer(adminToken()), null);
        RealHttp.send(port, "POST", ROLES, bearer(token("role:manage")), null);
        verify(roleRepository, never()).findAllSummaries();

        assertThat(list().status()).isEqualTo(200);

        verify(roleRepository, times(1)).findAllSummaries();
    }

    // ---------- query, method (XR-19, 20) ----------

    /** XR-19: query string (page, keyword, sort, size) bị bỏ qua → 200 như không tham số, kể cả giá trị lạ. */
    @Test
    void queryStringIsIgnored() throws Exception {
        List<String> baseline = codes(list());

        for (String q : List.of("?page=1&keyword=x&sort=name", "?size=abc&page=-1", "?%00=%ff", "?keyword=" + "a".repeat(500))) {
            Response r = RealHttp.send(port, "GET", ROLES + q, bearer(adminToken()), null);
            assertThat(r.status()).as(q).isEqualTo(200);
            assertThat(codes(r)).as(q).isEqualTo(baseline);
        }
    }

    /** XR-20 (cập nhật ở 0044): PUT/PATCH/DELETE → 401 không token, 403 thiếu quyền, 405 + Allow {GET, POST} khi đủ quyền; dữ liệu không đổi. */
    @Test
    void wrongMethodsAre405AfterAuth() throws Exception {
        long before = jdbc.queryForObject("select count(*) from identity.roles", Long.class);
        for (String method : List.of("PUT", "PATCH", "DELETE")) { // POST đã có API riêng từ 0044
            String body = "PUT".equals(method) || "PATCH".equals(method) ? "{\"code\":\"HACK\"}" : null;
            Map<String, String> admin = bearer(adminToken());
            admin.put("Content-Type", "application/json");
            assertError(RealHttp.send(port, method, ROLES, Map.of("Content-Type", "application/json"), body), 401,
                    ErrorCode.MISSING_ACCESS_TOKEN);
            Map<String, String> noPerm = bearer(token("role:manage"));
            noPerm.put("Content-Type", "application/json");
            assertError(RealHttp.send(port, method, ROLES, noPerm, body), 403, ErrorCode.FORBIDDEN);
            Response r = RealHttp.send(port, method, ROLES, admin, body);
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(java.util.Set.of(r.header("Allow").split(",\\s*"))).containsExactlyInAnyOrder("GET", "POST");
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.roles", Long.class)).isEqualTo(before);
    }

    // ---------- JWT sau V6 (XR-22) ----------

    /** XR-22: ADMIN thật đăng nhập → claim perms có role:read và gọi được API; token cấp trước V6 (không role:read) → 403; STAFF/CUSTOMER đăng nhập → 403. */
    @Test
    void loginIssuesRoleReadForAdminOnly() throws Exception {
        UUID admin = createUser("admin01", "ADMIN");
        createUser("staff01", "STAFF");
        createUser("customer01", "CUSTOMER");

        String adminAccess = loginAccess("admin01");
        String payload = new String(java.util.Base64.getUrlDecoder().decode(adminAccess.split("\\.")[1]), java.nio.charset.StandardCharsets.UTF_8);
        List<String> perms = new ArrayList<>();
        JSON.readTree(payload).path("perms").forEach(p -> perms.add(p.asText()));
        assertThat(perms).hasSize(14).contains("role:read", "role:manage");
        assertThat(RealHttp.send(port, "GET", ROLES, bearer(adminAccess), null).status()).isEqualTo(200);

        String legacy = jwtTokens.issue(admin, List.of("ADMIN"), perms.stream().filter(p -> !p.equals("role:read")).toList()).value();
        assertError(RealHttp.send(port, "GET", ROLES, bearer(legacy), null), 403, ErrorCode.FORBIDDEN);
        assertError(RealHttp.send(port, "GET", ROLES, bearer(loginAccess("staff01")), null), 403, ErrorCode.FORBIDDEN);
        assertError(RealHttp.send(port, "GET", ROLES, bearer(loginAccess("customer01")), null), 403, ErrorCode.FORBIDDEN);
    }

    private UUID createUser(String username, String role) {
        jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone, status, password_changed_at) "
                + "values (?, ?, ?, 'Nguyễn Văn A', '0912345678', 'ACTIVE', now())", username, username + "@example.com",
                encoder.encode(PASSWORD));
        UUID id = jdbc.queryForObject("select id from identity.users where username = ?", UUID.class, username);
        jdbc.update("insert into identity.user_roles (user_id, role_id) select ?, id from identity.roles where code = ?", id, role);
        return id;
    }

    private String loginAccess(String username) throws Exception {
        Response r = RealHttp.send(port, "POST", "/api/v1/auth/login", Map.of("Content-Type", "application/json"),
                CaptchaTestSupport.loginJson(port, answers, username, PASSWORD));
        assertThat(r.status()).isEqualTo(200);
        return JSON.readTree(r.body()).path("data").path("accessToken").asText();
    }

    // ---------- truy vấn, hạ tầng, log (XR-23, 24) ----------

    /** XR-23: một truy vấn danh sách duy nhất, không chạm quyền/gán quyền; câu JPQL không JOIN và chỉ chọn tám cột. */
    @Test
    void singleQueryWithoutPermissionJoin() throws Exception {
        insertRole("EXTRA1", null, false, true, T0);
        insertRole("EXTRA2", null, false, true, T0);
        clearInvocations(roleRepository);

        assertThat(list().status()).isEqualTo(200);

        verify(roleRepository, times(1)).findAllSummaries();
        verifyNoInteractions(permissionRepository, rolePermissionRepository);
        String jpql = RoleRepository.class.getMethod("findAllSummaries")
                .getAnnotation(org.springframework.data.jpa.repository.Query.class).value().toLowerCase();
        assertThat(jpql).doesNotContain("join").doesNotContain("permission").doesNotContain("deletedat,");
        assertThat(jpql).contains("r.deletedat is null").contains("order by r.createdat asc, r.code asc");
    }

    /** XR-24: DB hỏng giữa chừng → lỗi dạng bao (500/503), không lộ SQL, stack trace hay thông điệp nội bộ, và log không chứa token. */
    @Test
    void databaseFailureIsEnvelopedWithoutLeaks() throws Exception {
        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host:5432/db password=hunter2"))
                .when(roleRepository).findAllSummaries();
        String token = adminToken();

        Response r = RealHttp.send(port, "GET", ROLES, bearer(token), null);

        assertThat(r.status()).isIn(500, 503);
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isFalse();
        assertThat(j.path("error").path("code").asText()).isIn(ErrorCode.SERVICE_UNAVAILABLE.getCode(),
                ErrorCode.INTERNAL_SERVER_ERROR.getCode());
        assertThat(r.body()).doesNotContain("secret-host").doesNotContain("hunter2").doesNotContain("jdbc").doesNotContain("at com.");
        assertThat(logs.allText()).doesNotContain("hunter2").doesNotContain("secret-host").doesNotContain(token);
    }
}
