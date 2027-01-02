package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp thật cho {@code DELETE /api/v1/roles/{id}} (ticket 0046, ADR 0032): ứng dụng đầy đủ + Postgres 16 thật + HTTP thật
 * ({@link RealHttp}). Token phát bằng {@link JwtTokenService} (quyền kiểm bằng claim {@code perms}). Phủ XRD-01..33, 35 (đua DELETE
 * song song thật nhiều vòng, đua với PATCH, đua với bản mô phỏng thao tác gán bằng kết nối riêng, rollback bằng trigger Postgres);
 * XRD-30 kiểm cả ở đây (không có V9), XRD-34 hoãn (0036).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(RoleDeleteApiIntegrationTest.TestClockConfig.class)
class RoleDeleteApiIntegrationTest {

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
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Instant T0 = Instant.parse("2026-12-20T08:30:00Z");

    @Autowired JdbcTemplate jdbc;
    @Autowired MutableClock clock;
    @Autowired JwtTokenService jwtTokens;
    @LocalServerPort int port;
    @MockitoSpyBean RoleRepository roleRepository;

    private LogCapture logs;
    private final UUID actor = UUID.randomUUID();
    private int userSeq;

    /** Dọn dữ liệu, trả đồng hồ về giờ thật, bắt log và xóa lịch sử gọi của spy. */
    @BeforeEach
    void setUp() {
        wipe();
        clock.useSystemTime();
        logs = new LogCapture();
        clearInvocations(roleRepository);
    }

    /** Gỡ bộ bắt log, gỡ spy, trả đồng hồ và dọn dữ liệu. */
    @AfterEach
    void tearDown() {
        logs.close();
        reset(roleRepository);
        clock.useSystemTime();
        wipe();
    }

    private void wipe() {
        dropTriggers();
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
        jdbc.update("delete from identity.role_permissions where role_id in (select id from identity.roles where is_system = false)");
        jdbc.update("delete from identity.roles where is_system = false");
        jdbc.update("update identity.role_permissions set deleted_at = null where deleted_at is not null");
        jdbc.update("update identity.roles set deleted_at = null, version = 0 where deleted_at is not null or version <> 0");
    }

    private void dropTriggers() {
        jdbc.execute("drop trigger if exists trg_fail_role on identity.roles");
        jdbc.execute("drop trigger if exists trg_fail_role_permission on identity.role_permissions");
        jdbc.execute("drop trigger if exists trg_fail_audit on identity.user_security_events");
        jdbc.execute("drop function if exists identity.fail_write()");
    }

    /** Trigger làm lỗi mọi INSERT/UPDATE vào bảng cho trước (mô phỏng lỗi ghi role, role_permissions hoặc audit). */
    private void failWritesOn(String table, String trigger, String event) {
        jdbc.execute("create or replace function identity.fail_write() returns trigger language plpgsql as "
                + "$$ begin raise exception 'forced failure'; end $$");
        jdbc.execute("create trigger " + trigger + " before " + event + " on " + table + " for each row execute function identity.fail_write()");
    }

    // ---------- helpers ----------

    private String token(String... perms) {
        return jwtTokens.issue(actor, List.of("X"), List.of(perms)).value();
    }

    private String adminToken() {
        return token("role:read", "role:manage");
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return h;
    }

    private Response delete(String token, String id) throws Exception {
        return RealHttp.send(port, "DELETE", ROLES + "/" + id, bearer(token), null);
    }

    private Response delete(String id) throws Exception {
        return delete(adminToken(), id);
    }

    private static JsonNode json(Response r) throws Exception {
        return JSON.readTree(r.body());
    }

    private String seedRole(String code, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.roles (id, code, name, description, is_system, is_assignable, created_at, updated_at) "
                + "values (?, ?, ?, 'Mô tả', false, true, ?, ?)", id, code, name, Timestamp.from(T0), Timestamp.from(T0));
        return id.toString();
    }

    private String seedRole() {
        return seedRole("ORDER_MANAGER", "Order Manager");
    }

    private UUID permissionId(String code) {
        return jdbc.queryForObject("select id from identity.permissions where code = ?", UUID.class, code);
    }

    private void grant(String roleId, String permissionCode) {
        jdbc.update("insert into identity.role_permissions (role_id, permission_id) values (?::uuid, ?)", roleId, permissionId(permissionCode));
    }

    private UUID seedUser(String status, boolean deleted) {
        UUID id = UUID.randomUUID();
        int n = ++userSeq;
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status, created_at, updated_at, deleted_at) "
                + "values (?, ?, ?, 'x', 'Nguyễn Văn A', '0912345678', ?, ?, ?, ?)", id, "holder" + n, "holder" + n + "@example.com", status,
                Timestamp.from(T0), Timestamp.from(T0), deleted ? Timestamp.from(T0) : null);
        return id;
    }

    private void assign(UUID user, String roleId, boolean revoked) {
        jdbc.update("insert into identity.user_roles (user_id, role_id, deleted_at) values (?, ?::uuid, ?)", user, roleId,
                revoked ? Timestamp.from(T0) : null);
    }

    private Map<String, Object> row(String id) {
        return jdbc.queryForMap("select code, name, description, is_system, is_assignable, version, created_at, updated_at, deleted_at "
                + "from identity.roles where id = ?::uuid", id);
    }

    private long version(String id) {
        return ((Number) row(id).get("version")).longValue();
    }

    private long auditCount() {
        return jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ROLE_DELETED'", Long.class);
    }

    private long activeUserRoles(String roleId) {
        return jdbc.queryForObject("select count(*) from identity.user_roles where role_id = ?::uuid and deleted_at is null", Long.class, roleId);
    }

    private long activeRolePermissions(String roleId) {
        return jdbc.queryForObject("select count(*) from identity.role_permissions where role_id = ?::uuid and deleted_at is null", Long.class, roleId);
    }

    private long roleCount() {
        return jdbc.queryForObject("select count(*) from identity.roles", Long.class);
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

    private Connection rawConnection() throws Exception {
        Connection c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        c.setAutoCommit(false);
        return c;
    }

    // ---------- 200 (XRD-01, 02, 03) ----------

    /** XRD-01: xóa thành công → 200, data đúng 3 khóa, no-store, deleted_at/updated_at đặt và bằng deletedAt, version +1, code giữ nguyên. */
    @Test
    void adminDeletesCustomRole() throws Exception {
        String id = seedRole();
        grant(id, "role:read");
        grant(id, "user:read");

        Response r = delete(id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        JsonNode j = json(r);
        assertThat(j.fieldNames().next()).isEqualTo("success");
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        List<String> names = new ArrayList<>();
        j.path("data").fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactly("id", "deleted", "deletedAt");
        assertThat(j.path("data").path("id").asText()).isEqualTo(id);
        assertThat(j.path("data").path("deleted").isBoolean()).isTrue();
        assertThat(j.path("data").path("deleted").asBoolean()).isTrue();
        Instant deletedAt = Instant.parse(j.path("data").path("deletedAt").asText());
        assertThat(r.body()).doesNotContain("ORDER_MANAGER").doesNotContain("version").doesNotContain("permission");
        Map<String, Object> row = row(id);
        assertThat(((Timestamp) row.get("deleted_at")).toInstant()).isEqualTo(deletedAt);
        assertThat(((Timestamp) row.get("updated_at")).toInstant()).isEqualTo(deletedAt);
        assertThat(((Timestamp) row.get("created_at")).toInstant()).isEqualTo(T0);
        assertThat(((Number) row.get("version")).longValue()).isEqualTo(1L);
        assertThat(row.get("code")).isEqualTo("ORDER_MANAGER");
        assertThat(row.get("name")).isEqualTo("Order Manager");
        assertThat(row.get("is_system")).isEqualTo(false);
        assertThat(roleCount()).isEqualTo(4);
    }

    /** XRD-01: đồng hồ ứng dụng quyết định mốc xóa (cắt về mili giây), cùng giá trị ở response, hai cột và audit. */
    @Test
    void deletedAtComesFromClockAtMillisecondPrecision() throws Exception {
        String id = seedRole();
        clock.set(Instant.parse("2027-01-02T03:04:05.678901Z"));

        Response r = delete(id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("deletedAt").asText()).isEqualTo("2027-01-02T03:04:05.678Z");
        assertThat(((Timestamp) row(id).get("deleted_at")).toInstant()).isEqualTo(Instant.parse("2027-01-02T03:04:05.678Z"));
        String md = jdbc.queryForObject("select metadata->>'deletedAt' from identity.user_security_events where event_type = 'ROLE_DELETED'", String.class);
        assertThat(md).isEqualTo("2027-01-02T03:04:05.678Z");
    }

    /** XRD-02: role_permissions đang active → deleted_at = mốc xóa; mapping đã thu hồi từ trước giữ nguyên mốc; permissions và role khác không đổi; không xóa vật lý. */
    @Test
    void rolePermissionsAreSoftDeletedOnly() throws Exception {
        String id = seedRole();
        String other = seedRole("OTHER_ROLE", "Other");
        grant(id, "role:read");
        grant(id, "user:read");
        grant(id, "user:update");
        grant(other, "role:read");
        jdbc.update("update identity.role_permissions set deleted_at = ? where role_id = ?::uuid and permission_id = ?", Timestamp.from(T0), id, permissionId("user:update"));
        long permissionsBefore = jdbc.queryForObject("select count(*) from identity.permissions where deleted_at is null", Long.class);
        long systemLinksBefore = jdbc.queryForObject("select count(*) from identity.role_permissions where role_id in (select id from identity.roles where is_system)", Long.class);
        long totalBefore = jdbc.queryForObject("select count(*) from identity.role_permissions", Long.class);

        Response r = delete(id);

        assertThat(r.status()).isEqualTo(200);
        Instant deletedAt = Instant.parse(json(r).path("data").path("deletedAt").asText());
        List<Map<String, Object>> links = jdbc.queryForList("select permission_id, deleted_at from identity.role_permissions where role_id = ?::uuid", id);
        assertThat(links).hasSize(3);
        for (Map<String, Object> l : links) {
            Instant at = ((Timestamp) l.get("deleted_at")).toInstant();
            if (l.get("permission_id").equals(permissionId("user:update"))) {
                assertThat(at).as("mapping đã thu hồi trước đó giữ nguyên").isEqualTo(T0);
            } else {
                assertThat(at).isEqualTo(deletedAt);
            }
        }
        assertThat(activeRolePermissions(other)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.permissions where deleted_at is null", Long.class)).isEqualTo(permissionsBefore);
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions where role_id in (select id from identity.roles where is_system)", Long.class)).isEqualTo(systemLinksBefore);
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions", Long.class)).isEqualTo(totalBefore);
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions where role_id in (select id from identity.roles where is_system) and deleted_at is not null", Long.class)).isZero();
    }

    /** XRD-03: role không có permission nào vẫn xóa được. */
    @Test
    void roleWithoutPermissionsIsDeleted() throws Exception {
        String id = seedRole();

        assertThat(delete(id).status()).isEqualTo(200);
        assertThat(row(id).get("deleted_at")).isNotNull();
    }

    // ---------- 401, 403, 400 (XRD-04..07, 28, 29) ----------

    /** XRD-05: không token / sai lược đồ / token rác / hết hạn / sai loại → 401 đúng mã; không chạm bảng roles. */
    @Test
    void tokenProblemsAre401() throws Exception {
        String id = seedRole();

        assertError(RealHttp.send(port, "DELETE", ROLES + "/" + id, Map.of(), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(RealHttp.send(port, "DELETE", ROLES + "/" + id, Map.of("Authorization", "Basic abc"), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(RealHttp.send(port, "DELETE", ROLES + "/" + id, bearer("abc.def.ghi"), null), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        String expired;
        clock.set(Instant.parse("2020-01-01T00:00:00Z"));
        expired = adminToken();
        clock.useSystemTime();
        assertError(RealHttp.send(port, "DELETE", ROLES + "/" + id, bearer(expired), null), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);
        String refreshLike = jwtTokens.issue(actor, List.of("X"), List.of("role:manage")).value();
        assertError(RealHttp.send(port, "DELETE", ROLES + "/" + id, bearer(refreshLike.substring(0, refreshLike.length() - 3) + "abc"), null), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        assertThat(row(id).get("deleted_at")).isNull();
        verify(roleRepository, never()).findByIdForUpdate(any());
        assertThat(auditCount()).isZero();
    }

    /** XRD-04: STAFF, CUSTOMER, chỉ role:read → 403 FORBIDDEN, đến trước 400 (id rác, body) và 404; role nguyên. */
    @Test
    void withoutRoleManageIs403BeforeAnythingElse() throws Exception {
        String id = seedRole();
        for (String[] perms : new String[][] {{}, {"role:read"}, {"product:read", "order:read", "order:update"},
                {"product:read", "order:create", "order:read_own"}, {"user:read", "user:update", "user:delete"}}) {
            String t = token(perms);
            assertError(delete(t, id), 403, ErrorCode.FORBIDDEN);
            assertError(delete(t, "abc"), 403, ErrorCode.FORBIDDEN);
            assertError(delete(t, UUID.randomUUID().toString()), 403, ErrorCode.FORBIDDEN);
            assertError(RealHttp.send(port, "DELETE", ROLES + "/" + id, bearer(t), "{}"), 403, ErrorCode.FORBIDDEN);
        }
        assertThat(row(id).get("deleted_at")).isNull();
        verify(roleRepository, never()).findByIdForUpdate(any());
        assertThat(auditCount()).isZero();
    }

    /** XRD-28: thiếu hoặc sai X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID trước cả 401; role nguyên. */
    @Test
    void clientMessageIdIsCheckedFirst() throws Exception {
        String id = seedRole();

        Map<String, String> bad = bearer(adminToken());
        bad.put("X-Client-Message-Id", "not valid!");
        for (Response r : new Response[] {RealHttp.sendExact(port, "DELETE", ROLES + "/" + id, bearer(adminToken()), null),
                RealHttp.sendExact(port, "DELETE", ROLES + "/" + id, Map.of(), null), RealHttp.sendExact(port, "DELETE", ROLES + "/" + id, bad, null)}) {
            assertThat(r.status()).isEqualTo(400);
            assertThat(json(r).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        }
        assertThat(row(id).get("deleted_at")).isNull();
        assertThat(auditCount()).isZero();
    }

    /** XRD-06: id rác → 400 INVALID_UUID (thông điệp trung tính) trước 404; không truy vấn roles. */
    @Test
    void badIdIs400WithoutTouchingRoles() throws Exception {
        for (String id : new String[] {"abc", "1-1-1-1-1", "770e8400-e29b-41d4-a716-44665544000", "770e8400-e29b-41d4-a716-44665544000g", "%20"}) {
            Response r = delete(id);
            assertError(r, 400, ErrorCode.INVALID_UUID);
            assertThat(r.body()).doesNotContain("người dùng");
        }
        verify(roleRepository, never()).findByIdForUpdate(any());
        assertThat(auditCount()).isZero();
    }

    /** XRD-07, 29: body (kể cả {}) → 400 INVALID_REQUEST, role nguyên, không audit, không truy vấn roles; Content-Length: 0 và không body hợp lệ. */
    @Test
    void anyBodyIsInvalidRequest() throws Exception {
        String id = seedRole();
        for (String body : new String[] {"{}", "{\"a\":1}", "x", " "}) {
            for (String contentType : new String[] {"application/json", "text/plain", null}) {
                Map<String, String> h = bearer(adminToken());
                if (contentType != null) {
                    h.put("Content-Type", contentType);
                }
                assertError(RealHttp.send(port, "DELETE", ROLES + "/" + id, h, body), 400, ErrorCode.INVALID_REQUEST);
            }
        }
        assertThat(row(id).get("deleted_at")).isNull();
        assertThat(version(id)).isZero();
        assertThat(auditCount()).isZero();
        verify(roleRepository, never()).findByIdForUpdate(any());

        Map<String, String> json = bearer(adminToken());
        json.put("Content-Type", "application/json");
        assertThat(RealHttp.send(port, "DELETE", ROLES + "/" + id, json, null).status()).isEqualTo(200);
    }

    // ---------- 404, 403 system (XRD-08..10) ----------

    /** XRD-08, 09: id không tồn tại và role đã xóa mềm cùng 404 ROLE_NOT_FOUND, cùng thông điệp; lần hai không đổi version, không audit thêm. */
    @Test
    void unknownAndAlreadyDeletedAre404() throws Exception {
        String id = seedRole();
        assertError(delete(UUID.randomUUID().toString()), 404, ErrorCode.ROLE_NOT_FOUND);
        assertThat(auditCount()).isZero();

        assertThat(delete(id).status()).isEqualTo(200);
        Map<String, Object> afterFirst = row(id);
        Response second = delete(id);

        assertError(second, 404, ErrorCode.ROLE_NOT_FOUND);
        assertThat(json(second).path("error").path("message").asText()).isEqualTo(ErrorCode.ROLE_NOT_FOUND.getMessage());
        assertThat(row(id)).isEqualTo(afterFirst);
        assertThat(auditCount()).isEqualTo(1);
    }

    /** XRD-10: ADMIN, STAFF, CUSTOMER → 403 SYSTEM_ROLE_DELETION_NOT_ALLOWED kể cả khi không ai giữ; role, permission, audit nguyên. */
    @Test
    void systemRolesCannotBeDeleted() throws Exception {
        List<Map<String, Object>> systemRoles = jdbc.queryForList("select id::text as id, code from identity.roles where is_system order by code");
        assertThat(systemRoles).extracting(m -> m.get("code")).containsExactly("ADMIN", "CUSTOMER", "STAFF");
        long linksBefore = jdbc.queryForObject("select count(*) from identity.role_permissions where deleted_at is null", Long.class);
        jdbc.update("delete from identity.user_roles");

        for (Map<String, Object> role : systemRoles) {
            String id = (String) role.get("id");
            assertError(delete(id), 403, ErrorCode.SYSTEM_ROLE_DELETION_NOT_ALLOWED);
            assertThat(row(id).get("deleted_at")).as((String) role.get("code")).isNull();
            assertThat(version(id)).isZero();
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions where deleted_at is null", Long.class)).isEqualTo(linksBefore);
        assertThat(auditCount()).isZero();
    }

    // ---------- 409 in use (XRD-11..16, 32) ----------

    /** XRD-11, 12, 16: user ACTIVE, LOCKED hay DISABLED giữ role → 409 ROLE_IN_USE; role, role_permissions, user_roles nguyên; không audit; user không mất role. */
    @Test
    void roleHeldByAnyUserStatusIsInUse() throws Exception {
        for (String status : new String[] {"ACTIVE", "LOCKED", "DISABLED"}) {
            String id = seedRole("HELD_" + status, "Held " + status);
            grant(id, "role:read");
            UUID user = seedUser(status, false);
            assign(user, id, false);

            Response r = delete(id);

            assertError(r, 409, ErrorCode.ROLE_IN_USE);
            assertThat(r.body()).doesNotContain(id).doesNotContain("HELD_");
            assertThat(row(id).get("deleted_at")).as(status).isNull();
            assertThat(version(id)).isZero();
            assertThat(activeRolePermissions(id)).isEqualTo(1);
            assertThat(activeUserRoles(id)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where user_id = ? and role_id = ?::uuid and deleted_at is null", Long.class, user, id)).isEqualTo(1);
        }
        assertThat(auditCount()).isZero();
    }

    /** XRD-13: chỉ user đã xóa mềm giữ role → 200; user_roles nguyên (không xóa vật lý, không sửa). */
    @Test
    void softDeletedHolderDoesNotBlock() throws Exception {
        String id = seedRole();
        UUID user = seedUser("ACTIVE", true);
        assign(user, id, false);

        assertThat(delete(id).status()).isEqualTo(200);

        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where role_id = ?::uuid", Long.class, id)).isEqualTo(1);
        assertThat(activeUserRoles(id)).isEqualTo(1);
    }

    /** XRD-14: chỉ user_roles đã thu hồi (user còn sống) → 200. */
    @Test
    void revokedAssignmentDoesNotBlock() throws Exception {
        String id = seedRole();
        UUID user = seedUser("ACTIVE", false);
        assign(user, id, true);

        assertThat(delete(id).status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where role_id = ?::uuid and deleted_at is not null", Long.class, id)).isEqualTo(1);
    }

    /** XRD-15: một user sống + một user đã xóa mềm cùng giữ → 409 ROLE_IN_USE. */
    @Test
    void oneLiveHolderAmongDeletedOnesBlocks() throws Exception {
        String id = seedRole();
        assign(seedUser("ACTIVE", true), id, false);
        assign(seedUser("ACTIVE", false), id, false);

        assertError(delete(id), 409, ErrorCode.ROLE_IN_USE);
        assertThat(row(id).get("deleted_at")).isNull();
    }

    /** XRD-32: nhiều user giữ, gỡ hết (thu hồi qua DB) → xóa được (chỉ kiểm liên kết còn sống). */
    @Test
    void afterAllHoldersAreRevokedRoleCanBeDeleted() throws Exception {
        String id = seedRole();
        for (int i = 0; i < 3; i++) {
            assign(seedUser("ACTIVE", false), id, false);
        }
        assertError(delete(id), 409, ErrorCode.ROLE_IN_USE);

        jdbc.update("update identity.user_roles set deleted_at = now() where role_id = ?::uuid", id);

        assertThat(delete(id).status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where role_id = ?::uuid", Long.class, id)).isEqualTo(3);
    }

    // ---------- audit (XRD-17, 18) ----------

    /** XRD-17: đúng một ROLE_DELETED: user_id NULL, actor = ADMIN, SUCCESS, metadata đủ trường, không token/secret. */
    @Test
    void writesExactlyOneAuditEvent() throws Exception {
        String id = seedRole();
        String token = adminToken();

        Response r = delete(token, id);

        assertThat(r.status()).isEqualTo(200);
        List<Map<String, Object>> events = jdbc.queryForList("select user_id, actor_user_id, result, description, ip_address, user_agent, metadata::text as md "
                + "from identity.user_security_events where event_type = 'ROLE_DELETED'");
        assertThat(events).hasSize(1);
        Map<String, Object> e = events.get(0);
        assertThat(e.get("user_id")).isNull();
        assertThat(e.get("actor_user_id")).isEqualTo(actor);
        assertThat(e.get("result")).isEqualTo("SUCCESS");
        JsonNode md = JSON.readTree((String) e.get("md"));
        assertThat(md.path("roleId").asText()).isEqualTo(id);
        assertThat(md.path("roleCode").asText()).isEqualTo("ORDER_MANAGER");
        assertThat(md.path("roleName").asText()).isEqualTo("Order Manager");
        assertThat(md.path("isSystem").isBoolean()).isTrue();
        assertThat(md.path("isSystem").asBoolean()).isFalse();
        assertThat(md.path("deletedAt").asText()).isEqualTo(json(r).path("data").path("deletedAt").asText());
        assertThat(md.path("clientMessageId").asText()).startsWith("testuser-");
        assertThat(e.get("md").toString()).doesNotContain(token).doesNotContain("Bearer");
        assertThat(String.valueOf(e.get("description"))).doesNotContain(token);
    }

    /** XRD-18: mọi lần xóa thất bại (400, 403, 404, 409) không ghi thêm ROLE_DELETED. */
    @Test
    void failuresWriteNoAudit() throws Exception {
        String held = seedRole("HELD_ROLE", "Held");
        assign(seedUser("ACTIVE", false), held, false);
        String system = jdbc.queryForObject("select id::text from identity.roles where code = 'ADMIN'", String.class);

        delete(token("role:read"), held);
        delete("abc");
        RealHttp.send(port, "DELETE", ROLES + "/" + held, bearer(adminToken()), "{}");
        delete(UUID.randomUUID().toString());
        delete(system);
        delete(held);

        assertThat(auditCount()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events", Long.class)).isZero();
    }

    // ---------- tác động tới API khác (XRD-19..21, 27, 30, 31) ----------

    /** XRD-19: role đã xóa không còn trong GET /roles; response không lộ deletedAt/version. */
    @Test
    void deletedRoleDisappearsFromList() throws Exception {
        String id = seedRole();
        String other = seedRole("OTHER_ROLE", "Other");
        assertThat(delete(id).status()).isEqualTo(200);

        Response list = RealHttp.send(port, "GET", ROLES, bearer(adminToken()), null);

        assertThat(list.status()).isEqualTo(200);
        Set<String> ids = new java.util.HashSet<>();
        json(list).path("data").forEach(n -> ids.add(n.path("id").asText()));
        assertThat(ids).contains(other).doesNotContain(id).hasSize(4);
        assertThat(list.body()).doesNotContain("deletedAt").doesNotContain("version").doesNotContain("ORDER_MANAGER");
    }

    /** XRD-20: tạo role cùng mã (đúng và khác hoa/thường) sau khi xóa → 409 ROLE_CODE_ALREADY_EXISTS; hàng cũ còn nguyên code. */
    @Test
    void deletedCodeCannotBeReused() throws Exception {
        String id = seedRole();
        assertThat(delete(id).status()).isEqualTo(200);
        Map<String, String> h = bearer(adminToken());
        h.put("Content-Type", "application/json");

        for (String code : new String[] {"ORDER_MANAGER", "order_manager", "Order_Manager"}) {
            assertError(RealHttp.send(port, "POST", ROLES, h, "{\"code\":\"" + code + "\",\"name\":\"Mới\"}"), 409, ErrorCode.ROLE_CODE_ALREADY_EXISTS);
        }
        assertThat(roleCount()).isEqualTo(4);
        assertThat(row(id).get("code")).isEqualTo("ORDER_MANAGER");
        assertThat(row(id).get("deleted_at")).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from identity.roles where upper(code) = 'ORDER_MANAGER'", Long.class)).isEqualTo(1);
    }

    /** XRD-21: PATCH role đã xóa → 404; không có API khôi phục; hàng vẫn đã xóa. */
    @Test
    void deletedRoleCannotBeUpdatedOrRestored() throws Exception {
        String id = seedRole();
        assertThat(delete(id).status()).isEqualTo(200);
        Map<String, String> h = bearer(adminToken());
        h.put("Content-Type", "application/json");

        assertError(RealHttp.send(port, "PATCH", ROLES + "/" + id, h, "{\"name\":\"Sau khi xóa\"}"), 404, ErrorCode.ROLE_NOT_FOUND);
        for (String method : List.of("POST", "PUT", "PATCH", "GET")) {
            assertThat(RealHttp.send(port, method, ROLES + "/" + id + "/restore", h, "{}").status()).as(method).isIn(401, 403, 404, 405);
        }
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(row(id).get("deleted_at")).isNotNull();
        assertThat(version(id)).isEqualTo(1L);
    }

    /** XRD-27: DELETE /roles (không id) → 405 Allow GET, POST; /roles/{id} với method khác → 401, 403, 405 Allow PATCH, DELETE; /roles/{id}/x bị chặn. */
    @Test
    void methodRules() throws Exception {
        String id = seedRole();
        Response collection = RealHttp.send(port, "DELETE", ROLES, bearer(adminToken()), null);
        assertError(collection, 405, ErrorCode.METHOD_NOT_ALLOWED);
        assertThat(Set.of(collection.header("Allow").split(",\\s*"))).containsExactlyInAnyOrder("GET", "POST");

        for (String method : List.of("GET", "POST", "PUT")) {
            assertError(RealHttp.send(port, method, ROLES + "/" + id, Map.of(), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
            assertError(RealHttp.send(port, method, ROLES + "/" + id, bearer(token("role:manage")), null), 403, ErrorCode.FORBIDDEN);
            Response r = RealHttp.send(port, method, ROLES + "/" + id, bearer(adminToken()), null);
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(Set.of(r.header("Allow").split(",\\s*"))).containsExactlyInAnyOrder("PATCH", "DELETE");
        }
        for (String path : List.of(ROLES + "/" + id + "/x", ROLES + "/x/y")) {
            assertThat(RealHttp.send(port, "DELETE", path, bearer(adminToken()), null).status()).as(path).isIn(401, 403, 404);
        }
        assertThat(row(id).get("deleted_at")).isNull();
    }

    /** XRD-30: DB đã ở V8, không có V9; checksum V1-V8 là của tệp hiện tại (Flyway validate đã chạy lúc khởi động). */
    @Test
    void noNewMigration() {
        List<String> versions = jdbc.queryForList("select version from flyway_schema_history where success and version is not null order by installed_rank", String.class);
        assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6", "7", "8");
    }

    /** XRD-31: tạo (POST) → xóa (DELETE, id lấy từ Location) → liệt kê; mã cũ bị giữ. */
    @Test
    void createThenDeleteThenList() throws Exception {
        Map<String, String> h = bearer(adminToken());
        h.put("Content-Type", "application/json");
        Response created = RealHttp.send(port, "POST", ROLES, h, "{\"code\":\"FLOW_ROLE\",\"name\":\"Flow\"}");
        assertThat(created.status()).isEqualTo(201);

        Response deleted = RealHttp.send(port, "DELETE", created.header("Location"), bearer(adminToken()), null);

        assertThat(deleted.status()).isEqualTo(200);
        assertThat(json(deleted).path("data").path("id").asText()).isEqualTo(json(created).path("data").path("id").asText());
        assertThat(RealHttp.send(port, "GET", ROLES, bearer(adminToken()), null).body()).doesNotContain("FLOW_ROLE");
        assertError(RealHttp.send(port, "POST", ROLES, h, "{\"code\":\"FLOW_ROLE\",\"name\":\"Flow 2\"}"), 409, ErrorCode.ROLE_CODE_ALREADY_EXISTS);
    }

    // ---------- đua (XRD-22, 23, 24) ----------

    /** Khóa dòng bằng kết nối riêng cho tới khi gọi {@code release}; dùng để chứng minh DELETE thật sự chờ khóa. */
    private record Lock(Connection connection) implements AutoCloseable {

        static Lock acquire(Connection c, String roleId) throws Exception {
            try (PreparedStatement ps = c.prepareStatement("select id from identity.roles where id = ?::uuid and deleted_at is null for update")) {
                ps.setString(1, roleId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                }
            }
            return new Lock(c);
        }

        @Override
        public void close() throws Exception {
            connection.rollback();
            connection.close();
        }
    }

    /**
     * XRD-22: 2 đến 16 DELETE đồng thời (nhiều vòng) cùng role → đúng một 200; còn lại 404 (hoặc 409 ROLE_DELETE_CONFLICT nếu hết thời gian
     * chờ khóa), không bao giờ 500; đúng một audit; version tăng đúng 1; role_permissions đều đã thu hồi.
     */
    @Test
    void concurrentDeletesYieldExactlyOneSuccess() throws Exception {
        int notFound = 0;
        for (int round = 0; round < 8; round++) {
            int jobs = round == 0 ? 2 : 16;
            String id = seedRole("RACE_" + round, "Race " + round);
            grant(id, "role:read");
            grant(id, "user:read");
            String token = adminToken();
            CountDownLatch ready = new CountDownLatch(jobs);
            CountDownLatch go = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(jobs);
            List<Response> responses = new ArrayList<>();
            try {
                List<Future<Response>> futures = new ArrayList<>();
                for (int i = 0; i < jobs; i++) {
                    futures.add(pool.submit(() -> {
                        ready.countDown();
                        go.await();
                        return delete(token, id);
                    }));
                }
                ready.await();
                go.countDown();
                for (Future<Response> f : futures) {
                    responses.add(f.get());
                }
            } finally {
                pool.shutdownNow();
            }
            long ok = responses.stream().filter(r -> r.status() == 200).count();
            assertThat(ok).as("vòng " + round).isEqualTo(1);
            for (Response r : responses) {
                if (r.status() == 404) {
                    assertError(r, 404, ErrorCode.ROLE_NOT_FOUND);
                    notFound++;
                } else if (r.status() == 409) {
                    assertError(r, 409, ErrorCode.ROLE_DELETE_CONFLICT);
                } else {
                    assertThat(r.status()).as("vòng " + round).isEqualTo(200);
                }
            }
            assertThat(version(id)).as("version vòng " + round).isEqualTo(1L);
            assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ROLE_DELETED' and metadata->>'roleId' = ?", Long.class, id))
                    .as("audit vòng " + round).isEqualTo(1L);
            assertThat(activeRolePermissions(id)).isZero();
            assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions where role_id = ?::uuid", Long.class, id)).isEqualTo(2L);
        }
        assertThat(notFound).as("đua thật phải sinh ra 404 ở bên đến sau").isGreaterThan(0);
    }

    /** XRD-22 (xác định): DELETE thứ hai đến khi DELETE thứ nhất giữ khóa → chờ rồi thấy role đã xóa mềm → 404, không audit trùng. */
    @Test
    void secondDeleteWaitsForLockThenGets404() throws Exception {
        String id = seedRole();
        ExecutorService pool = Executors.newFixedThreadPool(1);
        try (Connection c = rawConnection()) {
            Lock.acquire(c, id);
            Future<Response> waiting = pool.submit(() -> delete(id));
            Thread.sleep(700);
            assertThat(waiting.isDone()).as("DELETE phải chờ khóa dòng").isFalse();
            try (PreparedStatement ps = c.prepareStatement("update identity.roles set deleted_at = now(), version = version + 1 where id = ?::uuid")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
            c.commit();

            assertError(waiting.get(10, TimeUnit.SECONDS), 404, ErrorCode.ROLE_NOT_FOUND);
            assertThat(auditCount()).isZero();
            assertThat(version(id)).isEqualTo(1L);
        } finally {
            pool.shutdownNow();
        }
    }

    /** XRD-22: giữ khóa quá thời gian chờ → 409 ROLE_DELETE_CONFLICT (không 500); role nguyên; thả khóa rồi gọi lại → 200. */
    @Test
    void lockTimeoutIsDeleteConflict() throws Exception {
        String id = seedRole();
        Response blocked;
        try (Lock lock = Lock.acquire(rawConnection(), id)) {
            long start = System.nanoTime();
            blocked = delete(id);
            long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start);
            assertThat(seconds).as("chờ khóa có giới hạn").isBetween(2L, 8L);
        }

        assertError(blocked, 409, ErrorCode.ROLE_DELETE_CONFLICT);
        assertThat(row(id).get("deleted_at")).isNull();
        assertThat(version(id)).isZero();
        assertThat(auditCount()).isZero();
        assertThat(logs.allText()).doesNotContain("55P03").doesNotContain("lock timeout");
        assertThat(delete(id).status()).isEqualTo(200);
    }

    /**
     * XRD-23: DELETE đua PATCH (0045) nhiều vòng → không 500; DELETE luôn 200 (không user); PATCH 200 (rồi DELETE xóa tiếp), 409
     * ROLE_UPDATE_CONFLICT hoặc 404; trạng thái cuối luôn là role đã xóa; tên chỉ đổi khi PATCH 200; version = số thao tác ghi thành công.
     */
    @Test
    void deleteRacingPatchNeverWritesAfterDelete() throws Exception {
        int patchWon = 0;
        int patchLost = 0;
        for (int round = 0; round < 24; round++) {
            String id = seedRole("PRACE_" + round, "Base");
            String token = adminToken();
            Map<String, String> h = bearer(token);
            h.put("Content-Type", "application/json");
            CountDownLatch go = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            Response del;
            Response patch;
            try {
                Future<Response> d = pool.submit(() -> { go.await(); return delete(token, id); });
                Future<Response> p = pool.submit(() -> { go.await(); return RealHttp.send(port, "PATCH", ROLES + "/" + id, h, "{\"name\":\"Patched\"}"); });
                go.countDown();
                del = d.get();
                patch = p.get();
            } finally {
                pool.shutdownNow();
            }
            assertThat(del.status()).as("DELETE vòng " + round).isEqualTo(200);
            assertThat(patch.status()).as("PATCH vòng " + round).isIn(200, 404, 409);
            if (patch.status() == 409) {
                assertError(patch, 409, ErrorCode.ROLE_UPDATE_CONFLICT);
            } else if (patch.status() == 404) {
                assertError(patch, 404, ErrorCode.ROLE_NOT_FOUND);
            }
            Map<String, Object> row = row(id);
            assertThat(row.get("deleted_at")).isNotNull();
            if (patch.status() == 200) {
                patchWon++;
                assertThat(row.get("name")).isEqualTo("Patched");
                assertThat(version(id)).isEqualTo(2L);
                assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ROLE_UPDATED' and metadata->>'roleId' = ?", Long.class, id)).isEqualTo(1L);
            } else {
                patchLost++;
                assertThat(row.get("name")).as("PATCH thua không được ghi").isEqualTo("Base");
                assertThat(version(id)).isEqualTo(1L);
                assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ROLE_UPDATED' and metadata->>'roleId' = ?", Long.class, id)).isZero();
            }
            assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ROLE_DELETED' and metadata->>'roleId' = ?", Long.class, id)).isEqualTo(1L);
        }
        assertThat(patchWon + patchLost).isEqualTo(24);
    }

    /**
     * XRD-23 (xác định): role bị DELETE (commit) giữa lúc PATCH tải role và lúc PATCH ghi → PATCH 409 ROLE_UPDATE_CONFLICT (vì DELETE
     * tăng version), không ghi gì lên dòng đã xóa; hàng giữ tên cũ, version = 1.
     */
    @Test
    void patchLosesWhenDeleteCommitsBetweenItsReadAndWrite() throws Exception {
        String id = seedRole();
        AtomicInteger calls = new AtomicInteger();
        AtomicBoolean deleted = new AtomicBoolean();
        doAnswer(inv -> {
            Object result = roleRepository.findById(UUID.fromString(id)); // đường đọc thật, cùng transaction của PATCH
            if (calls.incrementAndGet() == 2 && deleted.compareAndSet(false, true)) { // lần 2 là lần của writer (lần 1 là requireUpdatable)
                assertThat(delete(id).status()).isEqualTo(200); // một request DELETE thật, transaction và kết nối riêng
            }
            return result;
        }).when(roleRepository).findByIdAndDeletedAtIsNull(any());
        Map<String, String> h = bearer(adminToken());
        h.put("Content-Type", "application/json");

        Response patch = RealHttp.send(port, "PATCH", ROLES + "/" + id, h, "{\"name\":\"Đang sửa\"}");

        assertThat(deleted).isTrue();
        assertError(patch, 409, ErrorCode.ROLE_UPDATE_CONFLICT);
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(row(id).get("deleted_at")).isNotNull();
        assertThat(version(id)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ROLE_UPDATED'", Long.class)).isZero();
    }

    /**
     * Mô phỏng thao tác gán role (API gán chưa có, ADR 0032 điểm 9): kết nối riêng, khóa role {@code FOR UPDATE}, kiểm {@code deleted_at},
     * chèn {@code user_roles}, commit. Trả true nếu đã chèn.
     */
    private boolean simulateAssign(String roleId, UUID userId, CountDownLatch go) throws Exception {
        try (Connection c = rawConnection()) {
            go.await();
            boolean locked;
            try (PreparedStatement ps = c.prepareStatement("select id from identity.roles where id = ?::uuid and deleted_at is null for update")) {
                ps.setString(1, roleId);
                try (ResultSet rs = ps.executeQuery()) {
                    locked = rs.next();
                }
            }
            if (!locked) {
                c.rollback();
                return false;
            }
            try (PreparedStatement ps = c.prepareStatement("insert into identity.user_roles (user_id, role_id) values (?, ?::uuid)")) {
                ps.setObject(1, userId);
                ps.setString(2, roleId);
                ps.executeUpdate();
            }
            c.commit();
            return true;
        }
    }

    /**
     * XRD-24: DELETE đua với bản mô phỏng gán (nhiều vòng) → hoặc gán xong trước và DELETE là 409 ROLE_IN_USE, hoặc DELETE xong trước
     * và mô phỏng thấy role đã xóa nên không chèn; không bao giờ có user_roles hiệu lực trỏ vào role đã xóa mềm.
     */
    @Test
    void deleteRacingSimulatedAssignStaysConsistent() throws Exception {
        int assignedFirst = 0;
        int deletedFirst = 0;
        for (int round = 0; round < 30; round++) {
            String id = seedRole("ARACE_" + round, "Assign race " + round);
            UUID user = seedUser("ACTIVE", false);
            String token = adminToken();
            CountDownLatch go = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            Response del;
            boolean inserted;
            try {
                Future<Boolean> a = pool.submit(() -> simulateAssign(id, user, go));
                Future<Response> d = pool.submit(() -> { go.await(); return delete(token, id); });
                go.countDown();
                inserted = a.get();
                del = d.get();
            } finally {
                pool.shutdownNow();
            }
            if (inserted) {
                assignedFirst++;
                assertError(del, 409, ErrorCode.ROLE_IN_USE);
                assertThat(row(id).get("deleted_at")).as("vòng " + round).isNull();
                assertThat(activeUserRoles(id)).isEqualTo(1);
            } else {
                deletedFirst++;
                assertThat(del.status()).as("vòng " + round).isEqualTo(200);
                assertThat(row(id).get("deleted_at")).isNotNull();
                assertThat(activeUserRoles(id)).isZero();
            }
            assertThat(jdbc.queryForObject("select count(*) from identity.user_roles ur join identity.roles r on r.id = ur.role_id "
                    + "where ur.deleted_at is null and r.deleted_at is not null", Long.class)).as("vòng " + round).isZero();
        }
        assertThat(assignedFirst + deletedFirst).isEqualTo(30);
    }

    /** XRD-24 (xác định): mô phỏng gán giữ khóa, DELETE chờ; gán chèn user_roles rồi commit → DELETE thấy người giữ và trả 409 ROLE_IN_USE. */
    @Test
    void deleteWaitingOnAssignLockSeesTheNewHolder() throws Exception {
        String id = seedRole();
        UUID user = seedUser("ACTIVE", false);
        ExecutorService pool = Executors.newFixedThreadPool(1);
        try (Connection c = rawConnection()) {
            Lock.acquire(c, id);
            Future<Response> waiting = pool.submit(() -> delete(id));
            Thread.sleep(700);
            assertThat(waiting.isDone()).as("DELETE phải chờ khóa dòng của thao tác gán").isFalse();
            try (PreparedStatement ps = c.prepareStatement("insert into identity.user_roles (user_id, role_id) values (?, ?::uuid)")) {
                ps.setObject(1, user);
                ps.setString(2, id);
                ps.executeUpdate();
            }
            c.commit();

            assertError(waiting.get(10, TimeUnit.SECONDS), 409, ErrorCode.ROLE_IN_USE);
            assertThat(row(id).get("deleted_at")).isNull();
            assertThat(activeUserRoles(id)).isEqualTo(1);
            assertThat(auditCount()).isZero();
        } finally {
            pool.shutdownNow();
        }
    }

    /** XRD-24 (xác định): DELETE commit trước, mô phỏng gán đến sau khóa xong và thấy role đã xóa → không chèn. */
    @Test
    void assignAfterDeleteSeesDeletedRole() throws Exception {
        String id = seedRole();
        UUID user = seedUser("ACTIVE", false);
        assertThat(delete(id).status()).isEqualTo(200);

        boolean inserted = simulateAssign(id, user, new CountDownLatch(0));

        assertThat(inserted).isFalse();
        assertThat(activeUserRoles(id)).isZero();
    }

    // ---------- rollback (XRD-25, 26) ----------

    private void assertNothingChanged(String id, Map<String, Object> before, long activeLinksBefore) {
        assertThat(row(id)).isEqualTo(before);
        assertThat(activeRolePermissions(id)).isEqualTo(activeLinksBefore);
        assertThat(auditCount()).isZero();
    }

    /** XRD-25: insert audit lỗi (trigger) → 500 đúng envelope, rollback: role, version, role_permissions nguyên, không audit; bỏ trigger gọi lại → 200. */
    @Test
    void auditFailureRollsBackEverything() throws Exception {
        String id = seedRole();
        grant(id, "role:read");
        grant(id, "user:read");
        Map<String, Object> before = row(id);
        failWritesOn("identity.user_security_events", "trg_fail_audit", "insert");

        Response r = delete(id);

        assertError(r, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(r.body()).doesNotContain("forced failure").doesNotContain("trigger");
        assertNothingChanged(id, before, 2);

        dropTriggers();
        assertThat(delete(id).status()).isEqualTo(200);
        assertThat(auditCount()).isEqualTo(1);
        assertThat(version(id)).isEqualTo(1L);
        assertThat(activeRolePermissions(id)).isZero();
    }

    /** XRD-26: UPDATE roles lỗi (trigger) → 500 đúng envelope, không audit, role_permissions nguyên; bỏ trigger gọi lại → 200. */
    @Test
    void roleUpdateFailureRollsBackEverything() throws Exception {
        String id = seedRole();
        grant(id, "role:read");
        Map<String, Object> before = row(id);
        failWritesOn("identity.roles", "trg_fail_role", "update");

        assertError(delete(id), 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertNothingChanged(id, before, 1);

        dropTriggers();
        assertThat(delete(id).status()).isEqualTo(200);
    }

    /** XRD-26: UPDATE role_permissions lỗi (trigger) xảy ra SAU khi role đã bị đánh dấu xóa trong transaction → rollback cả role; không 200. */
    @Test
    void rolePermissionUpdateFailureRollsBackTheRoleToo() throws Exception {
        String id = seedRole();
        grant(id, "role:read");
        grant(id, "user:read");
        Map<String, Object> before = row(id);
        failWritesOn("identity.role_permissions", "trg_fail_role_permission", "update");

        Response r = delete(id);

        assertError(r, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertNothingChanged(id, before, 2);

        dropTriggers();
        assertThat(delete(id).status()).isEqualTo(200);
        assertThat(activeRolePermissions(id)).isZero();
    }

    // ---------- hạ tầng, log (XRD-33, 35) ----------

    /** XRD-33: DB tạm thời không khả dụng → 503 đúng envelope, không lộ SQL/URL; log không chứa token; dữ liệu nguyên. */
    @Test
    void databaseFailureIs503WithoutLeaks() throws Exception {
        String id = seedRole();
        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host:5432/db password=hunter2"))
                .when(roleRepository).setLocalLockTimeout(any());
        String token = adminToken();

        Response r = delete(token, id);

        assertError(r, 503, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(r.body()).doesNotContain("secret-host").doesNotContain("hunter2").doesNotContain("jdbc");
        assertThat(logs.allText()).doesNotContain("hunter2").doesNotContain("secret-host").doesNotContain(token);
        assertThat(row(id).get("deleted_at")).isNull();
    }

    /** XRD-35: log của lượt xóa thành công và các lượt lỗi không chứa token, SQL, stack trace hay tên/mã vai trò. */
    @Test
    void logsAreClean() throws Exception {
        String id = seedRole("SECRET_CODE_X", "TênBímật");
        String token = adminToken();
        delete(token, id);
        delete(token, id);
        delete(token, "abc");
        RealHttp.send(port, "DELETE", ROLES + "/" + id, bearer(token), "{}");
        String system = jdbc.queryForObject("select id::text from identity.roles where code = 'STAFF'", String.class);
        delete(token, system);

        assertThat(logs.allText()).doesNotContain(token).doesNotContain("Bearer ").doesNotContain("select ").doesNotContain("update identity")
                .doesNotContain("TênBímật").doesNotContain("SECRET_CODE_X");
        assertThat(logs.entries()).noneMatch(e -> e.thrown() != null);
    }
}
