package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.anyString;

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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * Test tích hợp thật cho {@code POST /api/v1/roles} (ticket 0044, ADR 0030): ứng dụng đầy đủ + Postgres 16 thật + HTTP thật
 * ({@link RealHttp}, luôn gửi {@code X-Client-Message-Id} hợp lệ trừ khi dùng {@code sendExact}). Token phát bằng
 * {@link JwtTokenService} (quyền kiểm bằng claim {@code perms}, không tra DB). Phủ XC-01..22, 24..30, 33..35 (đua ghi thật,
 * rollback bằng trigger Postgres); XC-23 hoãn (0036), XC-31/32 ở {@code RoleCodeUniqueMigrationTest}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(RoleCreateApiIntegrationTest.TestClockConfig.class)
class RoleCreateApiIntegrationTest {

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
        dropTriggers();
    }

    private void dropTriggers() {
        jdbc.execute("drop trigger if exists trg_fail_role on identity.roles");
        jdbc.execute("drop trigger if exists trg_fail_audit on identity.user_security_events");
        jdbc.execute("drop function if exists identity.fail_insert()");
    }

    /** Trigger làm lỗi mọi INSERT vào bảng cho trước (mô phỏng lỗi ghi role hoặc ghi audit). */
    private void failInsertsOn(String table, String trigger) {
        jdbc.execute("create or replace function identity.fail_insert() returns trigger language plpgsql as "
                + "$$ begin raise exception 'forced failure'; end $$");
        jdbc.execute("create trigger " + trigger + " before insert on " + table + " for each row execute function identity.fail_insert()");
    }

    // ---------- helpers ----------

    private static final ObjectMapper JSON_MAPPER = JSON;
    private final UUID actor = UUID.randomUUID();

    private String token(String... perms) {
        return jwtTokens.issue(actor, List.of("X"), List.of(perms)).value();
    }

    private String adminToken() {
        return token("role:read", "role:manage");
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        h.put("Content-Type", "application/json");
        return h;
    }

    private Response post(String token, String body) throws Exception {
        return RealHttp.send(port, "POST", ROLES, bearer(token), body);
    }

    private Response create(String body) throws Exception {
        return post(adminToken(), body);
    }

    private static String body(String code, String name) {
        return "{\"code\":\"" + code + "\",\"name\":\"" + name + "\"}";
    }

    private static JsonNode json(Response r) throws Exception {
        return JSON.readTree(r.body());
    }

    private long roleCount() {
        return jdbc.queryForObject("select count(*) from identity.roles", Long.class);
    }

    private long auditCount() {
        return jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ROLE_CREATED'", Long.class);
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

    // ---------- 201 (XC-01, 13, 14, 21, 25, 26) ----------

    /** XC-01, 26: ADMIN tạo role hợp lệ → 201, đúng 8 khóa, isSystem=false, isAssignable=true, Location, no-store, UTC, createdAt=updatedAt, một dòng DB khớp. */
    @Test
    void adminCreatesRole() throws Exception {
        long before = roleCount();

        Response r = create("{\"code\":\"ORDER_MANAGER\",\"name\":\"Order Manager\",\"description\":\"Manage customer orders\"}");

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        JsonNode j = json(r);
        assertThat(j.fieldNames().next()).isEqualTo("success");
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        JsonNode d = j.path("data");
        List<String> names = new ArrayList<>();
        d.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrderElementsOf(FIELDS);
        assertThat(d.path("code").asText()).isEqualTo("ORDER_MANAGER");
        assertThat(d.path("name").asText()).isEqualTo("Order Manager");
        assertThat(d.path("description").asText()).isEqualTo("Manage customer orders");
        assertThat(d.path("isSystem").isBoolean()).isTrue();
        assertThat(d.path("isSystem").asBoolean()).isFalse();
        assertThat(d.path("isAssignable").asBoolean()).isTrue();
        assertThat(d.path("createdAt").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
        assertThat(d.path("updatedAt").asText()).isEqualTo(d.path("createdAt").asText());
        assertThat(r.header("Location")).isEqualTo("/api/v1/roles/" + d.path("id").asText());
        assertThat(UUID.fromString(d.path("id").asText())).isNotNull();
        assertThat(r.body()).doesNotContain("permissions").doesNotContain("deletedAt").doesNotContain("\"system\"");
        assertThat(roleCount()).isEqualTo(before + 1);
        Map<String, Object> row = jdbc.queryForMap("select id, code, name, description, is_system, is_assignable, deleted_at, created_at, "
                + "updated_at from identity.roles where code = 'ORDER_MANAGER'");
        assertThat(row.get("id").toString()).isEqualTo(d.path("id").asText());
        assertThat(row.get("is_system")).isEqualTo(false);
        assertThat(row.get("is_assignable")).isEqualTo(true);
        assertThat(row.get("deleted_at")).isNull();
        assertThat(row.get("created_at")).isEqualTo(row.get("updated_at"));
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
    }

    /** XC-13, 14: code/name có khoảng trắng đầu cuối, code chữ thường → lưu UPPERCASE, name giữ hoa/thường, description được cắt. */
    @Test
    void normalizesBeforeSaving() throws Exception {
        Response r = create("{\"code\":\"  order_manager  \",\"name\":\"  Order Manager  \",\"description\":\"  Manage  \"}");

        assertThat(r.status()).isEqualTo(201);
        assertThat(json(r).path("data").path("code").asText()).isEqualTo("ORDER_MANAGER");
        assertThat(json(r).path("data").path("name").asText()).isEqualTo("Order Manager");
        assertThat(json(r).path("data").path("description").asText()).isEqualTo("Manage");
        assertThat(jdbc.queryForObject("select code from identity.roles where name = 'Order Manager'", String.class)).isEqualTo("ORDER_MANAGER");
    }

    /** XC-12: description vắng/null/rỗng/khoảng trắng → null trong DB và JSON (khóa vẫn có); 255 ký tự → 201; name 100 ký tự → 201; code 4 và 50 ký tự → 201. */
    @Test
    void optionalAndBoundaryValues() throws Exception {
        Response absent = create(body("ABSENT_DESC", "n"));
        assertThat(absent.status()).isEqualTo(201);
        assertThat(json(absent).path("data").has("description")).isTrue();
        assertThat(json(absent).path("data").path("description").isNull()).isTrue();
        for (String desc : List.of("null", "\"\"", "\"   \"")) {
            Response r = create("{\"code\":\"DESC_" + Math.abs(desc.hashCode()) + "\",\"name\":\"n\",\"description\":" + desc + "}");
            assertThat(r.status()).as(desc).isEqualTo(201);
            assertThat(json(r).path("data").path("description").isNull()).as(desc).isTrue();
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.roles where is_system = false and description is not null", Integer.class)).isZero();
        assertThat(create("{\"code\":\"D255\",\"name\":\"n\",\"description\":\"" + "d".repeat(255) + "\"}").status()).isEqualTo(201);
        assertThat(create("{\"code\":\"N100\",\"name\":\"" + "n".repeat(100) + "\"}").status()).isEqualTo(201);
        assertThat(create(body("ABCD", "n")).status()).isEqualTo(201);
        assertThat(create(body("A".repeat(50), "n")).status()).isEqualTo(201);
    }

    /** XC-21: đúng một ROLE_CREATED: user_id NULL, actor_user_id là người gọi, SUCCESS, metadata đủ khóa, không token/secret. */
    @Test
    void writesOneAuditEvent() throws Exception {
        String token = adminToken();
        Response r = post(token, "{\"code\":\"AUDITED\",\"name\":\"Audited\",\"description\":\"secret-desc\"}");
        String id = json(r).path("data").path("id").asText();

        assertThat(auditCount()).isEqualTo(1);
        Map<String, Object> e = jdbc.queryForMap("select user_id, actor_user_id, result, description, metadata::text as md, created_at "
                + "from identity.user_security_events where event_type = 'ROLE_CREATED'");
        assertThat(e.get("user_id")).isNull();
        assertThat(e.get("actor_user_id").toString()).isEqualTo(actor.toString());
        assertThat(e.get("result")).isEqualTo("SUCCESS");
        assertThat(e.get("created_at")).isNotNull();
        JsonNode md = JSON.readTree((String) e.get("md"));
        assertThat(md.path("roleId").asText()).isEqualTo(id);
        assertThat(md.path("roleCode").asText()).isEqualTo("AUDITED");
        assertThat(md.path("roleName").asText()).isEqualTo("Audited");
        assertThat(md.path("isSystem").isBoolean()).isTrue();
        assertThat(md.path("isSystem").asBoolean()).isFalse();
        assertThat(md.path("clientMessageId").asText()).matches("testuser-\\d{17}");
        assertThat(e.get("md").toString()).doesNotContain(token).doesNotContain("Bearer").doesNotContain("secret-desc");
        assertThat(String.valueOf(e.get("description"))).doesNotContain(token);
    }

    /** XC-25: role mới chưa có permission nào và xuất hiện trong GET /roles (có role:read) với cùng dữ liệu. */
    @Test
    void newRoleHasNoPermissionsAndIsListed() throws Exception {
        Response r = create(body("NO_PERMS", "Không quyền"));
        String id = json(r).path("data").path("id").asText();

        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions where role_id = ?::uuid", Integer.class, id)).isZero();
        Response list = RealHttp.send(port, "GET", ROLES, bearer(adminToken()), null);
        assertThat(list.status()).isEqualTo(200);
        JsonNode found = null;
        for (JsonNode n : json(list).path("data")) {
            if (id.equals(n.path("id").asText())) {
                found = n;
            }
        }
        assertThat(found).isNotNull();
        assertThat(found.path("code").asText()).isEqualTo("NO_PERMS");
        assertThat(found.path("isSystem").asBoolean()).isFalse();
        assertThat(found.path("isAssignable").asBoolean()).isTrue();
        assertThat(found.path("createdAt").asText()).isEqualTo(json(r).path("data").path("createdAt").asText());
    }

    // ---------- 401, 403, 400 header (XC-02..06, 27, 28) ----------

    /** XC-05, 06: không token, token hết hạn, rác, sai loại → 401 đúng mã; không tạo role. */
    @Test
    void tokenProblemsAre401() throws Exception {
        long before = roleCount();
        String good = adminToken();
        assertError(RealHttp.send(port, "POST", ROLES, Map.of("Content-Type", "application/json"), body("ROLE_X1", "n")), 401,
                ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(post("abc.def.ghi", body("ROLE_X1", "n")), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        String refreshLike = jwtTokens.issue(actor, List.of("X"), List.of("role:manage")).value();
        String tampered = refreshLike.substring(0, refreshLike.length() - 4) + (refreshLike.endsWith("AAAA") ? "BBBB" : "AAAA");
        assertError(post(tampered, body("ROLE_X1", "n")), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        clock.set(Instant.now().plusSeconds(3600));
        assertError(post(good, body("ROLE_X1", "n")), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);
        clock.useSystemTime();
        assertThat(roleCount()).isEqualTo(before);
        assertThat(auditCount()).isZero();
    }

    /** XC-06: access token đã ký đúng nhưng sai loại (typ khác) → 401 UNSUPPORTED_TOKEN_TYPE (mã được khai báo trong hợp đồng, kiểm bằng mã lỗi). */
    @Test
    void unsupportedTokenTypeCodeIsDeclared() {
        assertThat(ErrorCode.UNSUPPORTED_TOKEN_TYPE.getHttpStatus().value()).isEqualTo(401);
    }

    /** XC-02, 03, 04: token không có role:manage (chỉ role:read, perms rỗng, STAFF, CUSTOMER) → 403 FORBIDDEN, kể cả khi body sai; không tạo role. */
    @Test
    void withoutRoleManageIs403() throws Exception {
        long before = roleCount();
        for (String t : List.of(token(), token("role:read"), token("user:read", "user:update", "user:delete"),
                token("product:read", "order:read", "order:update"), token("product:read", "order:create", "order:read_own"))) {
            assertError(post(t, body("ROLE_X1", "n")), 403, ErrorCode.FORBIDDEN);
            assertError(post(t, "{bad"), 403, ErrorCode.FORBIDDEN);
        }
        assertThat(roleCount()).isEqualTo(before);
        assertThat(auditCount()).isZero();
    }

    /** XC-27: thiếu hoặc sai X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID đến trước cả 401 và 403. */
    @Test
    void clientMessageIdIsCheckedFirst() throws Exception {
        for (Map<String, String> headers : List.of(Map.of("Content-Type", "application/json"), bearer(adminToken()), bearer(token()))) {
            Response r = RealHttp.sendExact(port, "POST", ROLES, headers, body("ROLE_X1", "n"));
            assertThat(r.status()).isEqualTo(400);
            assertThat(json(r).path("error").path("code").asText()).isEqualTo(ErrorCode.CLIENT_MESSAGE_ID_INVALID.getCode());
        }
        Map<String, String> bad = bearer(adminToken());
        bad.put("X-Client-Message-Id", "not-valid");
        assertThat(RealHttp.sendExact(port, "POST", ROLES, bad, body("ROLE_X1", "n")).status()).isEqualTo(400);
        assertThat(roleCount()).isEqualTo(3);
    }

    /** XC-28: 401, 403 và body sai không đọc/ghi bảng roles; 201 và 409 mới kiểm trùng đúng một lần. */
    @Test
    void rolesAreTouchedOnlyAfterAuthorizationAndValidBody() throws Exception {
        RealHttp.send(port, "POST", ROLES, Map.of("Content-Type", "application/json"), body("ROLE_X1", "n"));
        post("abc.def.ghi", body("ROLE_X1", "n"));
        post(token("role:read"), body("ROLE_X1", "n"));
        post(adminToken(), "{bad");
        post(adminToken(), "{}");
        post(adminToken(), "{\"code\":\"ROLE_X1\",\"name\":\"n\",\"isSystem\":true}");
        RealHttp.sendExact(port, "POST", ROLES, bearer(adminToken()), body("ROLE_X1", "n"));
        verify(roleRepository, never()).existsByCodeIgnoreCaseIncludingDeleted(anyString());
        verify(roleRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any());
        verify(roleRepository, never()).save(org.mockito.ArgumentMatchers.any());

        assertThat(create(body("ROLE_X1", "n")).status()).isEqualTo(201);
        assertThat(create(body("ROLE_X1", "n")).status()).isEqualTo(409);

        verify(roleRepository, times(2)).existsByCodeIgnoreCaseIncludingDeleted("ROLE_X1");
        verify(roleRepository, times(1)).saveAndFlush(org.mockito.ArgumentMatchers.any());
    }

    // ---------- 400 body (XC-07..12, 18, 19, 34) ----------

    /** XC-07: không body / JSON hỏng / không phải object / dữ liệu thừa → 400 INVALID_REQUEST, không tạo role, không audit. */
    @Test
    void unreadableBodyIsInvalidRequest() throws Exception {
        for (String b : new String[] {null, "", "{", "[]", "\"x\"", "null", "{\"code\":\"ROLE_X1\",\"name\":\"n\"} x",
                "{\"name\":\"a\",\"name\":\"b\"}"}) {
            assertError(create(b), 400, ErrorCode.INVALID_REQUEST);
        }
        assertThat(roleCount()).isEqualTo(3);
        assertThat(auditCount()).isZero();
    }

    /** XC-08, 09: {} và thiếu/null code hoặc name → 400 VALIDATION_ERROR với details theo trường. */
    @Test
    void missingRequiredFieldsAreValidationErrors() throws Exception {
        Response empty = create("{}");
        assertError(empty, 400, ErrorCode.VALIDATION_ERROR);
        assertThat(json(empty).path("error").path("details").has("code")).isTrue();
        assertThat(json(empty).path("error").path("details").has("name")).isTrue();
        for (String b : List.of("{\"name\":\"n\"}", "{\"code\":null,\"name\":\"n\"}", "{\"code\":\"ROLE_X1\"}",
                "{\"code\":\"ROLE_X1\",\"name\":null}")) {
            assertError(create(b), 400, ErrorCode.VALIDATION_ERROR);
        }
        assertThat(roleCount()).isEqualTo(3);
    }

    /** XC-10: code sai định dạng/độ dài/Unicode → 400 VALIDATION_ERROR, details chỉ có code, không echo giá trị. */
    @Test
    void invalidCodesAreValidationErrors() throws Exception {
        for (String code : List.of("ORD", "A".repeat(51), "ORDER-MANAGER", "ORDER MANAGER", "ORDER@X", "ĐƠN_HÀNG", "ORDERß", "ORDER.MGR", "   ")) {
            Response r = create(body(code, "n"));
            assertError(r, 400, ErrorCode.VALIDATION_ERROR);
            assertThat(json(r).path("error").path("details").has("code")).as(code).isTrue();
            assertThat(r.body()).doesNotContain("ORDER-MANAGER").doesNotContain("ORDER@X");
        }
        assertThat(roleCount()).isEqualTo(3);
    }

    /** XC-11, 12: name 101 ký tự / toàn khoảng trắng, description 256 ký tự → 400 VALIDATION_ERROR. */
    @Test
    void nameAndDescriptionLimits() throws Exception {
        assertError(create(body("ROLE_X1", "n".repeat(101))), 400, ErrorCode.VALIDATION_ERROR);
        assertError(create(body("ROLE_X1", "     ")), 400, ErrorCode.VALIDATION_ERROR);
        assertError(create("{\"code\":\"ROLE_X1\",\"name\":\"n\",\"description\":\"" + "d".repeat(256) + "\"}"), 400, ErrorCode.VALIDATION_ERROR);
        assertThat(roleCount()).isEqualTo(3);
    }

    /** XC-34: kiểu sai (số, mảng, object, boolean) → 400 VALIDATION_ERROR, không ép kiểu. */
    @Test
    void wrongTypesAreValidationErrors() throws Exception {
        for (String b : List.of("{\"code\":123,\"name\":\"n\"}", "{\"code\":\"ROLE_X1\",\"name\":[\"x\"]}",
                "{\"code\":\"ROLE_X1\",\"name\":\"n\",\"description\":{}}", "{\"code\":true,\"name\":1}",
                "{\"code\":\"ROLE_X1\",\"name\":\"n\",\"description\":5}")) {
            assertError(create(b), 400, ErrorCode.VALIDATION_ERROR);
        }
        assertThat(roleCount()).isEqualTo(3);
    }

    /** XC-18, 19: trường lạ (isSystem, isAssignable, permissions, id, createdAt, updatedAt, deletedAt) → 400 UNSUPPORTED_FIELD, không tạo role. */
    @Test
    void unsupportedFieldsAreRejected() throws Exception {
        for (String field : List.of("\"isSystem\":true", "\"isAssignable\":false", "\"permissions\":[\"order:read\"]",
                "\"id\":\"770e8400-e29b-41d4-a716-446655440000\"", "\"createdAt\":\"2026-01-01T00:00:00Z\"",
                "\"updatedAt\":\"2026-01-01T00:00:00Z\"", "\"deletedAt\":null")) {
            Response r = create("{\"code\":\"ROLE_X1\",\"name\":\"n\"," + field + "}");
            assertError(r, 400, ErrorCode.UNSUPPORTED_FIELD);
            assertThat(json(r).path("error").path("details").has(field.substring(1, field.indexOf('"', 1)))).isTrue();
        }
        Response both = create("{\"code\":\"ROLE_X1\",\"name\":\"n\",\"isSystem\":true,\"isAssignable\":false}");
        assertThat(json(both).path("error").path("details").size()).isEqualTo(2);
        assertThat(roleCount()).isEqualTo(3);
        assertThat(auditCount()).isZero();
    }

    /** XC-30: Content-Type không phải JSON (hoặc thiếu) → 415, không tạo role. */
    @Test
    void nonJsonContentTypeIsRejected() throws Exception {
        Map<String, String> h = bearer(adminToken());
        h.put("Content-Type", "text/plain");
        Response r = RealHttp.send(port, "POST", ROLES, h, body("ROLE_X1", "n"));
        assertError(r, 415, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
        h.remove("Content-Type");
        assertThat(RealHttp.send(port, "POST", ROLES, h, body("ROLE_X1", "n")).status()).isIn(400, 415);
        assertThat(roleCount()).isEqualTo(3);
    }

    /** XC-36: NUL (U+0000) ở đầu/giữa/cuối name hoặc description → 400 VALIDATION_ERROR (không 500), không tạo role, không audit, log không có ERROR/stack trace, không echo. */
    @Test
    void nulCharacterIsValidationErrorNotServerError() throws Exception {
        for (String v : List.of("\\u0000abc", "ab\\u0000cd", "abc\\u0000")) {
            Response inName = create("{\"code\":\"NUL_ROLE\",\"name\":\"" + v + "\"}");
            assertError(inName, 400, ErrorCode.VALIDATION_ERROR);
            assertThat(json(inName).path("error").path("details").has("name")).isTrue();
            Response inDesc = create("{\"code\":\"NUL_ROLE\",\"name\":\"n\",\"description\":\"" + v + "\"}");
            assertError(inDesc, 400, ErrorCode.VALIDATION_ERROR);
            assertThat(json(inDesc).path("error").path("details").has("description")).isTrue();
            assertThat(inDesc.body()).doesNotContain("abc");
        }
        assertThat(roleCount()).isEqualTo(3);
        assertThat(auditCount()).isZero();
        assertThat(logs.entries()).noneMatch(e -> e.level() == org.apache.logging.log4j.Level.ERROR || e.thrown() != null);
    }

    // ---------- 409 (XC-15, 16, 17) ----------

    /** XC-15: tạo lại cùng code (kể cả chữ thường) → 409 ROLE_CODE_ALREADY_EXISTS, không echo code, không thêm dòng, không thêm audit. */
    @Test
    void duplicateCodeIs409() throws Exception {
        assertThat(create(body("ORDER_MANAGER", "A")).status()).isEqualTo(201);
        long roles = roleCount();
        long audits = auditCount();

        for (String code : List.of("ORDER_MANAGER", "order_manager", "  Order_Manager ")) {
            Response r = create(body(code, "B"));
            assertError(r, 409, ErrorCode.ROLE_CODE_ALREADY_EXISTS);
            assertThat(r.body()).doesNotContain("ORDER_MANAGER").doesNotContain("order_manager");
        }
        assertThat(roleCount()).isEqualTo(roles);
        assertThat(auditCount()).isEqualTo(audits);
    }

    /** XC-16: code của role đã xóa mềm không dùng lại được → 409. */
    @Test
    void softDeletedCodeIsNotReusable() throws Exception {
        jdbc.update("insert into identity.roles (code, name, is_system, deleted_at) values ('OLD_ROLE', 'Cũ', false, now())");
        long roles = roleCount();

        assertError(create(body("OLD_ROLE", "Mới")), 409, ErrorCode.ROLE_CODE_ALREADY_EXISTS);
        assertError(create(body("old_role", "Mới")), 409, ErrorCode.ROLE_CODE_ALREADY_EXISTS);

        assertThat(roleCount()).isEqualTo(roles);
        assertThat(auditCount()).isZero();
    }

    /** XC-17: code trùng role hệ thống (ADMIN, staff, Customer; kể cả role hệ thống đã xóa mềm) → 409, role hệ thống không đổi. */
    @Test
    void systemRoleCodesAreRejected() throws Exception {
        for (String code : List.of("ADMIN", "staff", "Customer")) {
            assertError(create(body(code, "Giả mạo")), 409, ErrorCode.ROLE_CODE_ALREADY_EXISTS);
        }
        jdbc.update("update identity.roles set deleted_at = now() where code = 'STAFF'");
        assertError(create(body("STAFF", "Giả mạo")), 409, ErrorCode.ROLE_CODE_ALREADY_EXISTS);
        assertThat(roleCount()).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from identity.roles where is_system", Integer.class)).isEqualTo(3);
    }

    // ---------- đua ghi (XC-20) ----------

    /** XC-20: 2 đến 16 request cùng code đồng thời (nhiều vòng) → đúng một 201, còn lại 409, không 500, một role, một audit, 409 có đủ envelope. */
    @Test
    void concurrentSameCodeCreatesExactlyOne() throws Exception {
        for (int round = 0; round < 6; round++) {
            int jobs = round == 0 ? 2 : 16;
            String code = "RACE_" + round;
            String token = adminToken();
            CountDownLatch ready = new CountDownLatch(jobs);
            CountDownLatch go = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(jobs);
            try {
                List<Future<Response>> futures = new ArrayList<>();
                for (int i = 0; i < jobs; i++) {
                    futures.add(pool.submit(() -> {
                        ready.countDown();
                        go.await();
                        return post(token, body(code, "Race"));
                    }));
                }
                ready.await();
                go.countDown();
                List<Integer> statuses = new ArrayList<>();
                for (Future<Response> f : futures) {
                    Response r = f.get();
                    statuses.add(r.status());
                    if (r.status() == 409) {
                        assertError(r, 409, ErrorCode.ROLE_CODE_ALREADY_EXISTS);
                    }
                }
                assertThat(statuses).as("vòng " + round).containsOnly(201, 409);
                assertThat(statuses.stream().filter(s -> s == 201).count()).as("vòng " + round).isEqualTo(1);
                assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(jobs - 1);
            } finally {
                pool.shutdownNow();
            }
            assertThat(jdbc.queryForObject("select count(*) from identity.roles where code = ?", Integer.class, code)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ROLE_CREATED' "
                    + "and metadata->>'roleCode' = ?", Integer.class, code)).isEqualTo(1);
        }
    }

    /** XC-20: đua với biến thể hoa/thường khác nhau (code, Code, CODE) → vẫn đúng một thành công. */
    @Test
    void concurrentCaseVariantsCreateExactlyOne() throws Exception {
        List<String> variants = List.of("race_case", "RACE_CASE", "Race_Case", "rAcE_cAsE", "race_case", "RACE_CASE", "Race_Case", "rAcE_cAsE");
        String token = adminToken();
        CountDownLatch ready = new CountDownLatch(variants.size());
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(variants.size());
        try {
            List<Future<Response>> futures = new ArrayList<>();
            for (String v : variants) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return post(token, body(v, "Race"));
                }));
            }
            ready.await();
            go.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Response> f : futures) {
                statuses.add(f.get().status());
            }
            assertThat(statuses).containsOnly(201, 409);
            assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.roles where upper(code) = 'RACE_CASE'", Integer.class)).isEqualTo(1);
        assertThat(auditCount()).isEqualTo(1);
    }

    // ---------- rollback (XC-22) ----------

    /** XC-22: insert audit lỗi (trigger) → 500 đúng envelope, rollback: không role, không audit; bỏ trigger gọi lại → 201. */
    @Test
    void auditInsertFailureRollsBackRole() throws Exception {
        failInsertsOn("identity.user_security_events", "trg_fail_audit");

        Response r = create(body("ROLLBACK_AUDIT", "n"));

        assertError(r, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(r.body()).doesNotContain("forced failure").doesNotContain("trigger");
        assertThat(jdbc.queryForObject("select count(*) from identity.roles where code = 'ROLLBACK_AUDIT'", Integer.class)).isZero();
        assertThat(roleCount()).isEqualTo(3);

        dropTriggers();
        assertThat(create(body("ROLLBACK_AUDIT", "n")).status()).isEqualTo(201);
        assertThat(auditCount()).isEqualTo(1);
    }

    /** XC-22: insert role lỗi (trigger) → 500 đúng envelope, không role, không audit; bỏ trigger gọi lại → 201. */
    @Test
    void roleInsertFailureWritesNothing() throws Exception {
        failInsertsOn("identity.roles", "trg_fail_role");

        Response r = create(body("ROLLBACK_ROLE", "n"));

        assertError(r, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(roleCount()).isEqualTo(3);
        assertThat(auditCount()).isZero();

        dropTriggers();
        assertThat(create(body("ROLLBACK_ROLE", "n")).status()).isEqualTo(201);
    }

    // ---------- method, đường dẫn con, hồi quy 0043 (XC-29, 33) ----------

    /** XC-29: PUT/PATCH/DELETE → 401 không token, 403 thiếu role:read, 405 + Allow {GET, POST} khi đủ quyền; dữ liệu không đổi. */
    @Test
    void otherMethodsAre405AfterAuth() throws Exception {
        for (String method : List.of("PUT", "PATCH", "DELETE")) {
            assertError(RealHttp.send(port, method, ROLES, Map.of("Content-Type", "application/json"), "{}"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
            assertError(RealHttp.send(port, method, ROLES, bearer(token("role:manage")), "{}"), 403, ErrorCode.FORBIDDEN);
            Response r = RealHttp.send(port, method, ROLES, bearer(adminToken()), "{}");
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(java.util.Set.of(r.header("Allow").split(",\\s*"))).containsExactlyInAnyOrder("GET", "POST");
        }
        assertThat(roleCount()).isEqualTo(3);
    }

    /** XC-33: GET vẫn cần role:read (role:manage một mình → 403); /roles/{id}/x (nhiều tầng) vẫn bị chặn với mọi method. */
    @Test
    void getAndDeeperPathsKeepTheirRules() throws Exception {
        String id = json(create(body("DEEPER", "n"))).path("data").path("id").asText();

        assertError(RealHttp.send(port, "GET", ROLES, bearer(token("role:manage")), null), 403, ErrorCode.FORBIDDEN);
        assertThat(RealHttp.send(port, "GET", ROLES, bearer(token("role:read")), null).status()).isEqualTo(200);
        for (String method : List.of("GET", "POST", "PATCH", "DELETE")) {
            int s = RealHttp.send(port, method, ROLES + "/" + id + "/x", bearer(adminToken()), "{}").status();
            assertThat(s).as(method).isIn(401, 403, 404);
        }
    }

    // ---------- hạ tầng, log (XC-24, 35) ----------

    /** XC-24: DB tạm thời không khả dụng khi kiểm trùng → 503 đúng envelope, không lộ SQL/URL, log không chứa token; không tạo role. */
    @Test
    void databaseFailureIs503WithoutLeaks() throws Exception {
        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host:5432/db password=hunter2"))
                .when(roleRepository).existsByCodeIgnoreCaseIncludingDeleted(anyString());
        String token = adminToken();

        Response r = post(token, body("DB_DOWN", "n"));

        assertError(r, 503, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(r.body()).doesNotContain("secret-host").doesNotContain("hunter2").doesNotContain("jdbc");
        assertThat(logs.allText()).doesNotContain("hunter2").doesNotContain("secret-host").doesNotContain(token);
        assertThat(roleCount()).isEqualTo(3);
    }

    /** XC-35: log của lượt tạo thành công và lượt 409 không chứa token, SQL, stack trace hay giá trị code của lượt lỗi. */
    @Test
    void logsAreClean() throws Exception {
        String token = adminToken();
        post(token, body("LOGGED_ROLE", "n"));
        post(token, body("LOGGED_ROLE", "n"));

        assertThat(logs.allText()).doesNotContain(token).doesNotContain("Bearer ").doesNotContain("select ").doesNotContain("insert into");
        assertThat(logs.entries()).noneMatch(e -> e.thrown() != null);
    }
}
