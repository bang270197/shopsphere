package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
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
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * Test tích hợp thật cho {@code PATCH /api/v1/roles/{id}} (ticket 0045, ADR 0031): ứng dụng đầy đủ + Postgres 16 thật + HTTP thật
 * ({@link RealHttp}). Token phát bằng {@link JwtTokenService} (quyền kiểm bằng claim {@code perms}). Phủ XRU-01..25, 27, 29..31
 * (đua ghi thật nhiều vòng, rollback bằng trigger Postgres); XRU-26 ở {@code RoleVersionMigrationTest}, XRU-28 hoãn (0036).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(RoleUpdateApiIntegrationTest.TestClockConfig.class)
class RoleUpdateApiIntegrationTest {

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
    private static final List<String> FIELDS = List.of("id", "code", "name", "description", "isSystem", "isAssignable",
            "createdAt", "updatedAt");
    private static final Instant T0 = Instant.parse("2026-12-20T08:30:00Z");

    @Autowired JdbcTemplate jdbc;
    @Autowired MutableClock clock;
    @Autowired JwtTokenService jwtTokens;
    @LocalServerPort int port;
    @MockitoSpyBean RoleRepository roleRepository;

    private LogCapture logs;
    private final UUID actor = UUID.randomUUID();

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
        jdbc.update("update identity.roles set deleted_at = null, version = 0 where deleted_at is not null or version <> 0");
    }

    private void dropTriggers() {
        jdbc.execute("drop trigger if exists trg_fail_role on identity.roles");
        jdbc.execute("drop trigger if exists trg_fail_audit on identity.user_security_events");
        jdbc.execute("drop function if exists identity.fail_write()");
    }

    /** Trigger làm lỗi mọi INSERT/UPDATE vào bảng cho trước (mô phỏng lỗi ghi role hoặc ghi audit). */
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
        h.put("Content-Type", "application/json");
        return h;
    }

    private Response patch(String token, String id, String body) throws Exception {
        return RealHttp.send(port, "PATCH", ROLES + "/" + id, bearer(token), body);
    }

    private Response update(String id, String body) throws Exception {
        return patch(adminToken(), id, body);
    }

    private static JsonNode json(Response r) throws Exception {
        return JSON.readTree(r.body());
    }

    /** Tạo vai trò tùy chỉnh trực tiếp bằng SQL (createdAt cố định ở quá khứ để updatedAt mới luôn lớn hơn). */
    private String seedRole(String code, String name, String description, boolean assignable) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.roles (id, code, name, description, is_system, is_assignable, created_at, updated_at) "
                + "values (?, ?, ?, ?, false, ?, ?, ?)", id, code, name, description, assignable, Timestamp.from(T0), Timestamp.from(T0));
        return id.toString();
    }

    private String seedRole() {
        return seedRole("ORDER_MANAGER", "Order Manager", "Manage orders", true);
    }

    private Map<String, Object> row(String id) {
        return jdbc.queryForMap("select code, name, description, is_system, is_assignable, version, created_at, updated_at, deleted_at "
                + "from identity.roles where id = ?::uuid", id);
    }

    private long auditCount() {
        return jdbc.queryForObject("select count(*) from identity.user_security_events where event_type = 'ROLE_UPDATED'", Long.class);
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

    // ---------- 200 (XRU-01, 02, 15) ----------

    /** XRU-01: đổi cả ba trường → 200, đúng 8 khóa, giá trị mới, code/isSystem/createdAt giữ nguyên, updatedAt mới, version +1, no-store. */
    @Test
    void adminUpdatesAllFields() throws Exception {
        String id = seedRole();

        Response r = update(id, "{\"name\":\"Order Supervisor\",\"description\":\"Supervise orders\",\"isAssignable\":false}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        JsonNode j = json(r);
        assertThat(j.fieldNames().next()).isEqualTo("success");
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        JsonNode d = j.path("data");
        List<String> names = new ArrayList<>();
        d.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrderElementsOf(FIELDS);
        assertThat(d.path("id").asText()).isEqualTo(id);
        assertThat(d.path("code").asText()).isEqualTo("ORDER_MANAGER");
        assertThat(d.path("name").asText()).isEqualTo("Order Supervisor");
        assertThat(d.path("description").asText()).isEqualTo("Supervise orders");
        assertThat(d.path("isSystem").isBoolean()).isTrue();
        assertThat(d.path("isSystem").asBoolean()).isFalse();
        assertThat(d.path("isAssignable").asBoolean()).isFalse();
        assertThat(d.path("createdAt").asText()).isEqualTo("2026-12-20T08:30:00Z");
        assertThat(Instant.parse(d.path("updatedAt").asText())).isAfter(T0);
        assertThat(r.body()).doesNotContain("version").doesNotContain("deletedAt").doesNotContain("permissions");
        Map<String, Object> row = row(id);
        assertThat(row.get("name")).isEqualTo("Order Supervisor");
        assertThat(row.get("description")).isEqualTo("Supervise orders");
        assertThat(row.get("is_assignable")).isEqualTo(false);
        assertThat(row.get("code")).isEqualTo("ORDER_MANAGER");
        assertThat(row.get("is_system")).isEqualTo(false);
        assertThat(row.get("deleted_at")).isNull();
        assertThat(((Number) row.get("version")).longValue()).isEqualTo(1L);
        assertThat(((Timestamp) row.get("created_at")).toInstant()).isEqualTo(T0);
        // JSON làm tròn xuống mili giây, cột DB giữ micro giây.
        assertThat(((Timestamp) row.get("updated_at")).toInstant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS))
                .isEqualTo(Instant.parse(d.path("updatedAt").asText()));
    }

    /** XRU-02: chỉ gửi name / chỉ description / chỉ isAssignable → chỉ trường đó đổi; mỗi lần version +1. */
    @Test
    void partialUpdatesChangeOnlyThatField() throws Exception {
        String id = seedRole();

        assertThat(update(id, "{\"name\":\"Tên mới\"}").status()).isEqualTo(200);
        Map<String, Object> a = row(id);
        assertThat(a.get("name")).isEqualTo("Tên mới");
        assertThat(a.get("description")).isEqualTo("Manage orders");
        assertThat(a.get("is_assignable")).isEqualTo(true);

        assertThat(update(id, "{\"description\":\"Mô tả mới\"}").status()).isEqualTo(200);
        Map<String, Object> b = row(id);
        assertThat(b.get("name")).isEqualTo("Tên mới");
        assertThat(b.get("description")).isEqualTo("Mô tả mới");
        assertThat(b.get("is_assignable")).isEqualTo(true);

        assertThat(update(id, "{\"isAssignable\":false}").status()).isEqualTo(200);
        Map<String, Object> c = row(id);
        assertThat(c.get("name")).isEqualTo("Tên mới");
        assertThat(c.get("description")).isEqualTo("Mô tả mới");
        assertThat(c.get("is_assignable")).isEqualTo(false);
        assertThat(((Number) c.get("version")).longValue()).isEqualTo(3L);
        assertThat(auditCount()).isEqualTo(3);
    }

    /** XRU-15: name/description được cắt hai đầu, giữ khoảng trắng giữa và hoa/thường; tab/LF/CR hợp lệ. */
    @Test
    void trimsButKeepsInnerSpaces() throws Exception {
        String id = seedRole();

        Response r = update(id, "{\"name\":\"  Order   Supervisor \",\"description\":\"  Mô  tả\\tvà\\nxuống dòng  \"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("name").asText()).isEqualTo("Order   Supervisor");
        assertThat(json(r).path("data").path("description").asText()).isEqualTo("Mô  tả\tvà\nxuống dòng");
        assertThat(row(id).get("name")).isEqualTo("Order   Supervisor");
    }

    // ---------- 401, 403, 400 header (XRU-03, 04, 23, 24) ----------

    /** XRU-04: không token / hết hạn / rác / bị sửa → 401 đúng mã; role không đổi. */
    @Test
    void tokenProblemsAre401() throws Exception {
        String id = seedRole();
        String good = adminToken();
        assertError(RealHttp.send(port, "PATCH", ROLES + "/" + id, Map.of("Content-Type", "application/json"), "{\"name\":\"x\"}"), 401,
                ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(patch("abc.def.ghi", id, "{\"name\":\"x\"}"), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        String tampered = good.substring(0, good.length() - 4) + (good.endsWith("AAAA") ? "BBBB" : "AAAA");
        assertError(patch(tampered, id, "{\"name\":\"x\"}"), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        clock.set(Instant.now().plusSeconds(3600));
        assertError(patch(good, id, "{\"name\":\"x\"}"), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);
        clock.useSystemTime();
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(auditCount()).isZero();
        assertThat(ErrorCode.UNSUPPORTED_TOKEN_TYPE.getHttpStatus().value()).isEqualTo(401);
    }

    /** XRU-03: không có role:manage (role:read, STAFF, CUSTOMER, rỗng) → 403 FORBIDDEN đến trước 400 (id rác, body sai) và 404 (id lạ). */
    @Test
    void withoutRoleManageIs403BeforeAnythingElse() throws Exception {
        String id = seedRole();
        for (String t : List.of(token(), token("role:read"), token("user:read", "user:update", "user:delete"),
                token("product:read", "order:read", "order:update"), token("product:read", "order:create", "order:read_own"))) {
            assertError(patch(t, id, "{\"name\":\"x\"}"), 403, ErrorCode.FORBIDDEN);
            assertError(patch(t, "abc", "{bad"), 403, ErrorCode.FORBIDDEN);
            assertError(patch(t, UUID.randomUUID().toString(), "{\"name\":\"x\"}"), 403, ErrorCode.FORBIDDEN);
        }
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(auditCount()).isZero();
    }

    /** XRU-23: thiếu hoặc sai X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID đến trước cả 401 và 403. */
    @Test
    void clientMessageIdIsCheckedFirst() throws Exception {
        String id = seedRole();
        for (Map<String, String> headers : List.of(Map.of("Content-Type", "application/json"), bearer(adminToken()), bearer(token()))) {
            Response r = RealHttp.sendExact(port, "PATCH", ROLES + "/" + id, headers, "{\"name\":\"x\"}");
            assertThat(r.status()).isEqualTo(400);
            assertThat(json(r).path("error").path("code").asText()).isEqualTo(ErrorCode.CLIENT_MESSAGE_ID_INVALID.getCode());
        }
        Map<String, String> bad = bearer(adminToken());
        bad.put("X-Client-Message-Id", "not-valid");
        assertThat(RealHttp.sendExact(port, "PATCH", ROLES + "/" + id, bad, "{\"name\":\"x\"}").status()).isEqualTo(400);
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
    }

    /** XRU-24: 401, 403, id rác và body sai không đọc/ghi bảng roles; chỉ request qua hết kiểm tra mới đọc (requireUpdatable + writer) và ghi. */
    @Test
    void rolesAreTouchedOnlyAfterAuthorizationAndValidInput() throws Exception {
        String id = seedRole();
        RealHttp.send(port, "PATCH", ROLES + "/" + id, Map.of("Content-Type", "application/json"), "{\"name\":\"x\"}");
        patch("abc.def.ghi", id, "{\"name\":\"x\"}");
        patch(token("role:read"), id, "{\"name\":\"x\"}");
        patch(adminToken(), "abc", "{\"name\":\"x\"}");
        patch(adminToken(), id, "{bad");
        patch(adminToken(), id, "{}");
        patch(adminToken(), id, "{\"code\":\"X\"}");
        patch(adminToken(), id, "{\"name\":null}");
        RealHttp.sendExact(port, "PATCH", ROLES + "/" + id, bearer(adminToken()), "{\"name\":\"x\"}");
        verify(roleRepository, never()).findByIdAndDeletedAtIsNull(any());
        verify(roleRepository, never()).saveAndFlush(any());
        verify(roleRepository, never()).save(any());

        assertThat(update(id, "{\"name\":\"Mới\"}").status()).isEqualTo(200);

        verify(roleRepository, times(2)).findByIdAndDeletedAtIsNull(UUID.fromString(id)); // requireUpdatable + writer
        verify(roleRepository, times(1)).saveAndFlush(any());
    }

    // ---------- 400 id, body (XRU-05, 08..14) ----------

    /** XRU-05: id rác / thiếu ký tự / có khoảng trắng đầu / ký tự không hex → 400 INVALID_UUID (thông điệp trung tính, không echo), đến trước cả body sai. */
    @Test
    void badIdIs400BeforeBody() throws Exception {
        String id = seedRole();
        for (String bad : new String[] {"abc", "1-1-1-1-1", id.substring(1), id + "0", "%20" + id, id.replace('-', '_'), "zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz"}) {
            Response r = patch(adminToken(), bad, "{bad");
            assertError(r, 400, ErrorCode.INVALID_UUID);
            assertThat(json(r).path("error").path("message").asText()).isEqualTo("Mã định danh không đúng định dạng UUID");
            assertThat(r.body()).doesNotContain(bad);
        }
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(auditCount()).isZero();
    }

    /** XRU-08: không body / JSON hỏng / không phải object / dữ liệu thừa / khóa trùng / {} → 400 INVALID_REQUEST, dữ liệu nguyên. */
    @Test
    void unreadableBodyIsInvalidRequest() throws Exception {
        String id = seedRole();
        for (String b : new String[] {null, "", "{", "[]", "\"x\"", "null", "{}", "{\"name\":\"a\"} x", "{\"name\":\"a\",\"name\":\"b\"}"}) {
            assertError(update(id, b), 400, ErrorCode.INVALID_REQUEST);
        }
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(auditCount()).isZero();
    }

    /** XRU-09: trường lạ (code, id, isSystem, permissions, mốc thời gian, tùy ý) → 400 UNSUPPORTED_FIELD kể cả khi kèm giá trị sai; không đổi dữ liệu. */
    @Test
    void unsupportedFieldsAreRejected() throws Exception {
        String id = seedRole();
        for (String f : List.of("code", "id", "isSystem", "permissions", "createdAt", "updatedAt", "deletedAt", "version", "anything")) {
            Response r = update(id, "{\"name\":\"Hợp lệ\",\"" + f + "\":\"x\"}");
            assertError(r, 400, ErrorCode.UNSUPPORTED_FIELD);
            assertThat(json(r).path("error").path("details").has(f)).as(f).isTrue();
            assertError(update(id, "{\"name\":null,\"isAssignable\":\"x\",\"" + f + "\":1}"), 400, ErrorCode.UNSUPPORTED_FIELD);
        }
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(auditCount()).isZero();
    }

    /** XRU-10: name null / rỗng / khoảng trắng / 101 ký tự / sai kiểu → 400 VALIDATION_ERROR (details chỉ có name, không echo); 100 ký tự → 200. */
    @Test
    void nameValidation() throws Exception {
        String id = seedRole();
        for (String n : List.of("null", "\"\"", "\"   \"", "\"" + "n".repeat(101) + "\"", "1", "[\"a\"]", "{}", "true")) {
            Response r = update(id, "{\"name\":" + n + "}");
            assertError(r, 400, ErrorCode.VALIDATION_ERROR);
            assertThat(json(r).path("error").path("details").has("name")).as(n).isTrue();
            assertThat(json(r).path("error").path("details").size()).isEqualTo(1);
        }
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(update(id, "{\"name\":\"" + "n".repeat(100) + "\"}").status()).isEqualTo(200);
        assertThat(((String) row(id).get("name"))).hasSize(100);
    }

    /** XRU-11: description null / "" / khoảng trắng → 200 và mô tả thành null (cả DB lẫn JSON, khóa vẫn có). */
    @Test
    void blankDescriptionClearsIt() throws Exception {
        for (String d : List.of("null", "\"\"", "\"   \"")) {
            String id = seedRole("CLEAR_" + Math.abs(d.hashCode()), "n", "Có mô tả", true);
            Response r = update(id, "{\"description\":" + d + "}");
            assertThat(r.status()).as(d).isEqualTo(200);
            assertThat(json(r).path("data").has("description")).isTrue();
            assertThat(json(r).path("data").path("description").isNull()).as(d).isTrue();
            assertThat(row(id).get("description")).as(d).isNull();
        }
    }

    /** XRU-12: description 256 ký tự / sai kiểu → 400; 255 ký tự → 200. */
    @Test
    void descriptionValidation() throws Exception {
        String id = seedRole();
        for (String d : List.of("\"" + "d".repeat(256) + "\"", "1", "[]", "{}", "false")) {
            Response r = update(id, "{\"description\":" + d + "}");
            assertError(r, 400, ErrorCode.VALIDATION_ERROR);
            assertThat(json(r).path("error").path("details").has("description")).isTrue();
        }
        assertThat(row(id).get("description")).isEqualTo("Manage orders");
        assertThat(update(id, "{\"description\":\"" + "d".repeat(255) + "\"}").status()).isEqualTo(200);
    }

    /** XRU-13: isAssignable null / "true" / 1 / mảng → 400 VALIDATION_ERROR (không ép kiểu); dữ liệu nguyên. */
    @Test
    void assignableMustBeBoolean() throws Exception {
        String id = seedRole();
        for (String v : List.of("null", "\"true\"", "\"false\"", "1", "0", "[]", "{}")) {
            Response r = update(id, "{\"isAssignable\":" + v + "}");
            assertError(r, 400, ErrorCode.VALIDATION_ERROR);
            assertThat(json(r).path("error").path("details").has("isAssignable")).as(v).isTrue();
        }
        assertThat(row(id).get("is_assignable")).isEqualTo(true);
        assertThat(auditCount()).isZero();
    }

    /** XRU-14: NUL / C0 / DEL ở đầu, giữa, cuối name hoặc description → 400 VALIDATION_ERROR (không 500), không đổi, không audit, log không ERROR/stack, không echo. */
    @Test
    void controlCharactersAreValidationErrorsNotServerErrors() throws Exception {
        String id = seedRole();
        for (String c : List.of("\\u0000", "\\u0001", "\\u0008", "\\u001b", "\\u007f")) {
            for (String v : List.of(c + "abc", "ab" + c + "cd", "abc" + c)) {
                Response inName = update(id, "{\"name\":\"" + v + "\"}");
                assertError(inName, 400, ErrorCode.VALIDATION_ERROR);
                assertThat(json(inName).path("error").path("details").has("name")).isTrue();
                Response inDesc = update(id, "{\"description\":\"" + v + "\"}");
                assertError(inDesc, 400, ErrorCode.VALIDATION_ERROR);
                assertThat(json(inDesc).path("error").path("details").has("description")).isTrue();
                assertThat(inDesc.body()).doesNotContain("abc");
            }
        }
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(row(id).get("description")).isEqualTo("Manage orders");
        assertThat(auditCount()).isZero();
        assertThat(logs.entries()).noneMatch(e -> e.level() == org.apache.logging.log4j.Level.ERROR || e.thrown() != null);
    }

    // ---------- 404, 403 system (XRU-06, 07) ----------

    /** XRU-06: UUID hợp lệ không tồn tại hoặc đã xóa mềm (body hợp lệ) → 404 ROLE_NOT_FOUND không echo id; body sai vẫn 400 trước 404. */
    @Test
    void unknownOrDeletedRoleIs404() throws Exception {
        String deleted = seedRole("DELETED_ROLE", "n", null, true);
        jdbc.update("update identity.roles set deleted_at = now() where id = ?::uuid", deleted);
        for (String id : List.of(UUID.randomUUID().toString(), deleted, UUID.randomUUID().toString().toUpperCase())) {
            Response r = update(id, "{\"name\":\"x\"}");
            assertError(r, 404, ErrorCode.ROLE_NOT_FOUND);
            assertThat(r.body()).doesNotContain(id);
        }
        assertError(update(UUID.randomUUID().toString(), "{}"), 400, ErrorCode.INVALID_REQUEST);
        assertThat(auditCount()).isZero();
        assertThat(jdbc.queryForObject("select deleted_at is not null from identity.roles where id = ?::uuid", Boolean.class, deleted)).isTrue();
    }

    /** XRU-07: ADMIN/STAFF/CUSTOMER → 403 SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED (cả body no-op), dữ liệu/version/audit không đổi; chữ hoa của id không ảnh hưởng. */
    @Test
    void systemRolesAreImmutable() throws Exception {
        Map<String, Object> before = new HashMap<>();
        for (String code : List.of("ADMIN", "STAFF", "CUSTOMER")) {
            String id = jdbc.queryForObject("select id::text from identity.roles where code = ?", String.class, code);
            before.put(code, jdbc.queryForMap("select * from identity.roles where id = ?::uuid", id));
            assertError(update(id, "{\"name\":\"Hacked\",\"description\":\"x\",\"isAssignable\":false}"), 403, ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED);
            assertError(update(id.toUpperCase(), "{\"name\":\"" + jdbc.queryForObject("select name from identity.roles where id = ?::uuid", String.class, id) + "\"}"),
                    403, ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED);
            assertThat(jdbc.queryForMap("select * from identity.roles where id = ?::uuid", id)).isEqualTo(before.get(code));
        }
        assertThat(auditCount()).isZero();
    }

    // ---------- no-op, audit, isAssignable (XRU-16, 17, 18) ----------

    /** XRU-16: gửi đúng giá trị hiện tại (sau chuẩn hóa) → 200 role hiện tại; updated_at, version không đổi; 0 audit. */
    @Test
    void noOpChangesNothing() throws Exception {
        String id = seedRole();
        Map<String, Object> before = row(id);

        for (String body : List.of("{\"name\":\"Order Manager\"}", "{\"name\":\"  Order Manager  \",\"description\":\" Manage orders \",\"isAssignable\":true}",
                "{\"description\":\"Manage orders\"}", "{\"isAssignable\":true}")) {
            Response r = update(id, body);
            assertThat(r.status()).as(body).isEqualTo(200);
            assertThat(r.header("Cache-Control")).contains("no-store");
            JsonNode d = json(r).path("data");
            assertThat(d.path("name").asText()).isEqualTo("Order Manager");
            assertThat(d.path("updatedAt").asText()).isEqualTo("2026-12-20T08:30:00Z");
        }
        assertThat(row(id)).isEqualTo(before);
        assertThat(auditCount()).isZero();
        verify(roleRepository, never()).saveAndFlush(any());

        String noDesc = seedRole("NO_DESC", "n", null, false);
        assertThat(update(noDesc, "{\"description\":null}").status()).isEqualTo(200);
        assertThat(update(noDesc, "{\"description\":\"  \"}").status()).isEqualTo(200);
        assertThat(((Number) row(noDesc).get("version")).longValue()).isZero();
        assertThat(auditCount()).isZero();
    }

    /** XRU-17: đổi name + isAssignable → đúng một ROLE_UPDATED: user_id NULL, actor = người gọi, SUCCESS, changes chỉ gồm hai trường; không token/secret. */
    @Test
    void writesOneAuditEventWithChangedFieldsOnly() throws Exception {
        String id = seedRole();
        String token = adminToken();

        Response r = patch(token, id, "{\"name\":\"Order Supervisor\",\"description\":\"Manage orders\",\"isAssignable\":false}");
        assertThat(r.status()).isEqualTo(200);

        assertThat(auditCount()).isEqualTo(1);
        Map<String, Object> e = jdbc.queryForMap("select user_id, actor_user_id, result, description, metadata::text as md, created_at "
                + "from identity.user_security_events where event_type = 'ROLE_UPDATED'");
        assertThat(e.get("user_id")).isNull();
        assertThat(e.get("actor_user_id").toString()).isEqualTo(actor.toString());
        assertThat(e.get("result")).isEqualTo("SUCCESS");
        assertThat(e.get("created_at")).isNotNull();
        JsonNode md = JSON.readTree((String) e.get("md"));
        assertThat(md.path("roleId").asText()).isEqualTo(id);
        assertThat(md.path("roleCode").asText()).isEqualTo("ORDER_MANAGER");
        assertThat(md.path("clientMessageId").asText()).matches("testuser-\\d{17}");
        JsonNode changes = md.path("changes");
        List<String> keys = new ArrayList<>();
        changes.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("name", "isAssignable");
        assertThat(changes.path("name").path("oldValue").asText()).isEqualTo("Order Manager");
        assertThat(changes.path("name").path("newValue").asText()).isEqualTo("Order Supervisor");
        assertThat(changes.path("isAssignable").path("oldValue").isBoolean()).isTrue();
        assertThat(changes.path("isAssignable").path("oldValue").asBoolean()).isTrue();
        assertThat(changes.path("isAssignable").path("newValue").asBoolean()).isFalse();
        assertThat(e.get("md").toString()).doesNotContain(token).doesNotContain("Bearer");
        assertThat(String.valueOf(e.get("description"))).doesNotContain(token);

        // xóa mô tả: oldValue là chuỗi, newValue là null (khóa vẫn có)
        assertThat(update(id, "{\"description\":null}").status()).isEqualTo(200);
        String md2 = jdbc.queryForObject("select metadata::text from identity.user_security_events where event_type = 'ROLE_UPDATED' "
                + "order by created_at desc limit 1", String.class);
        JsonNode c2 = JSON.readTree(md2).path("changes").path("description");
        assertThat(c2.path("oldValue").asText()).isEqualTo("Manage orders");
        assertThat(c2.has("newValue")).isTrue();
        assertThat(c2.path("newValue").isNull()).isTrue();
    }

    /** XRU-18: đổi isAssignable true→false→true không đụng user_roles: user đang giữ role vẫn giữ, role không tự gán cho ai. */
    @Test
    void assignableFlagNeverTouchesUserRoles() throws Exception {
        String id = seedRole();
        UUID user = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status, created_at, updated_at) "
                + "values (?, 'holder1', 'holder1@example.com', 'x', 'Nguyễn Văn A', '0912345678', 'ACTIVE', ?, ?)", user, Timestamp.from(T0), Timestamp.from(T0));
        jdbc.update("insert into identity.user_roles (user_id, role_id) values (?, ?::uuid)", user, id);
        UUID other = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status, created_at, updated_at) "
                + "values (?, 'other1', 'other1@example.com', 'x', 'Nguyễn Văn B', '0912345679', 'ACTIVE', ?, ?)", other, Timestamp.from(T0), Timestamp.from(T0));

        assertThat(update(id, "{\"isAssignable\":false}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where role_id = ?::uuid and deleted_at is null", Integer.class, id)).isEqualTo(1);
        assertThat(update(id, "{\"isAssignable\":true}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where role_id = ?::uuid and deleted_at is null", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where user_id = ?", Integer.class, other)).isZero();
        assertThat(jdbc.queryForObject("select user_id from identity.user_roles where role_id = ?::uuid", UUID.class, id)).isEqualTo(user);
    }

    // ---------- đua ghi (XRU-19, 21) ----------

    /**
     * XRU-19: 2 đến 16 PATCH đồng thời (nhiều vòng) cùng role, mỗi request đổi sang một tên riêng → không 500; chỉ 200 hoặc 409; version =
     * số 200; số audit = số 200; chuỗi audit liền mạch từ tên gốc tới tên cuối (không mất cập nhật); ít nhất một vòng có 409 thật.
     */
    @Test
    void concurrentUpdatesNeverLoseAnUpdate() throws Exception {
        int conflicts = 0;
        for (int round = 0; round < 8; round++) {
            int jobs = round == 0 ? 2 : 16;
            String id = seedRole("RACE_" + round, "Base", null, true);
            String token = adminToken();
            CountDownLatch ready = new CountDownLatch(jobs);
            CountDownLatch go = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(jobs);
            List<Integer> statuses = new ArrayList<>();
            try {
                List<Future<Response>> futures = new ArrayList<>();
                for (int i = 0; i < jobs; i++) {
                    String name = "N" + round + "_" + i;
                    futures.add(pool.submit(() -> {
                        ready.countDown();
                        go.await();
                        return patch(token, id, "{\"name\":\"" + name + "\"}");
                    }));
                }
                ready.await();
                go.countDown();
                for (Future<Response> f : futures) {
                    Response r = f.get();
                    statuses.add(r.status());
                    if (r.status() == 409) {
                        assertError(r, 409, ErrorCode.ROLE_UPDATE_CONFLICT);
                    }
                }
            } finally {
                pool.shutdownNow();
            }
            long ok = statuses.stream().filter(s -> s == 200).count();
            conflicts += statuses.stream().filter(s -> s == 409).count();
            assertThat(statuses).as("vòng " + round).allMatch(st -> st == 200 || st == 409);
            assertThat(ok).as("vòng " + round).isGreaterThanOrEqualTo(1);
            assertThat(((Number) row(id).get("version")).longValue()).as("version vòng " + round).isEqualTo(ok);
            List<Map<String, Object>> audits = jdbc.queryForList("select metadata::text as md from identity.user_security_events "
                    + "where event_type = 'ROLE_UPDATED' and metadata->>'roleId' = ?", id);
            assertThat(audits).as("audit vòng " + round).hasSize((int) ok);
            Map<String, String> next = new HashMap<>();
            for (Map<String, Object> a : audits) {
                JsonNode n = JSON.readTree((String) a.get("md")).path("changes").path("name");
                assertThat(next.put(n.path("oldValue").asText(), n.path("newValue").asText())).as("không có hai audit cùng oldValue").isNull();
            }
            String cursor = "Base";
            for (int i = 0; i < ok; i++) {
                cursor = next.get(cursor);
                assertThat(cursor).as("chuỗi audit đứt").isNotNull();
            }
            assertThat(cursor).isEqualTo(row(id).get("name"));
        }
        assertThat(conflicts).as("đua ghi thật phải sinh ra 409").isGreaterThan(0);
    }

    /** XRU-19: hai PATCH khác trường đồng thời cũng không ghi đè nhau: nếu cả hai 200 thì cả hai thay đổi đều còn; nếu một bên 409 thì bên kia thắng. */
    @Test
    void concurrentDifferentFieldsNeverOverwrite() throws Exception {
        for (int round = 0; round < 6; round++) {
            String id = seedRole("DIFF_" + round, "Base", "Base desc", true);
            String token = adminToken();
            CountDownLatch go = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<Response> a = pool.submit(() -> { go.await(); return patch(token, id, "{\"name\":\"A\"}"); });
                Future<Response> b = pool.submit(() -> { go.await(); return patch(token, id, "{\"description\":\"B\"}"); });
                go.countDown();
                int sa = a.get().status();
                int sb = b.get().status();
                assertThat(List.of(sa, sb)).allMatch(st -> st == 200 || st == 409).contains(200);
                Map<String, Object> row = row(id);
                if (sa == 200) {
                    assertThat(row.get("name")).isEqualTo("A");
                }
                if (sb == 200) {
                    assertThat(row.get("description")).isEqualTo("B");
                }
                assertThat(((Number) row.get("version")).longValue()).isEqualTo((sa == 200 ? 1 : 0) + (sb == 200 ? 1 : 0));
            } finally {
                pool.shutdownNow();
            }
        }
    }

    /** XRU-21: role bị xóa mềm giữa lúc tải và lúc ghi (xóa mềm tăng version) → không 500, 409; role vẫn bị xóa, không audit. */
    @Test
    void roleSoftDeletedMidFlightIsNot500() throws Exception {
        String id = seedRole();
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(inv -> {
            Object result = roleRepository.findById(UUID.fromString(id)); // đường đọc thật (có @SQLRestriction), cùng transaction
            if (calls.incrementAndGet() == 2) { // lần 2 là lần của writer (lần 1 là requireUpdatable)
                // Kết nối riêng ngoài transaction của request (JdbcTemplate sẽ dùng chung kết nối của transaction đang chạy trên luồng này).
                try (java.sql.Connection c = java.sql.DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                        java.sql.Statement st = c.createStatement()) {
                    st.executeUpdate("update identity.roles set deleted_at = now(), version = version + 1 where id = '" + id + "'");
                }
            }
            return result;
        }).when(roleRepository).findByIdAndDeletedAtIsNull(any());

        Response r = update(id, "{\"name\":\"Đang sửa\"}");

        assertThat(r.status()).isIn(404, 409);
        assertError(r, r.status(), r.status() == 404 ? ErrorCode.ROLE_NOT_FOUND : ErrorCode.ROLE_UPDATE_CONFLICT);
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(row(id).get("deleted_at")).isNotNull();
        assertThat(auditCount()).isZero();
    }

    // ---------- rollback (XRU-20) ----------

    /** XRU-20: insert audit lỗi (trigger) → 500 đúng envelope, rollback: role, version, audit nguyên; bỏ trigger gọi lại → 200. */
    @Test
    void auditFailureRollsBackRoleUpdate() throws Exception {
        String id = seedRole();
        Map<String, Object> before = row(id);
        failWritesOn("identity.user_security_events", "trg_fail_audit", "insert");

        Response r = update(id, "{\"name\":\"Không được lưu\"}");

        assertError(r, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(r.body()).doesNotContain("forced failure").doesNotContain("trigger");
        assertThat(row(id)).isEqualTo(before);
        assertThat(auditCount()).isZero();

        dropTriggers();
        assertThat(update(id, "{\"name\":\"Được lưu\"}").status()).isEqualTo(200);
        assertThat(auditCount()).isEqualTo(1);
        assertThat(((Number) row(id).get("version")).longValue()).isEqualTo(1L);
    }

    /** XRU-20: UPDATE roles lỗi (trigger) → 500 đúng envelope, không audit, version nguyên; bỏ trigger gọi lại → 200. */
    @Test
    void roleUpdateFailureWritesNothing() throws Exception {
        String id = seedRole();
        Map<String, Object> before = row(id);
        failWritesOn("identity.roles", "trg_fail_role", "update");

        assertError(update(id, "{\"name\":\"Không được lưu\"}"), 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(row(id)).isEqualTo(before);
        assertThat(auditCount()).isZero();

        dropTriggers();
        assertThat(update(id, "{\"name\":\"Được lưu\"}").status()).isEqualTo(200);
    }

    // ---------- method, hồi quy (XRU-22, 25, 27, 30) ----------

    /** XRU-22: PATCH /roles (không id) → 405 Allow GET, POST; /roles/{id} với method khác → 401, 403 (thiếu role:read), 405 Allow: PATCH; /roles/{id}/x bị chặn. */
    @Test
    void methodRules() throws Exception {
        String id = seedRole();
        Response collection = RealHttp.send(port, "PATCH", ROLES, bearer(adminToken()), "{\"name\":\"x\"}");
        assertError(collection, 405, ErrorCode.METHOD_NOT_ALLOWED);
        assertThat(java.util.Set.of(collection.header("Allow").split(",\\s*"))).containsExactlyInAnyOrder("GET", "POST");

        for (String method : List.of("GET", "POST", "PUT", "DELETE")) {
            assertError(RealHttp.send(port, method, ROLES + "/" + id, Map.of("Content-Type", "application/json"), "{}"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
            assertError(RealHttp.send(port, method, ROLES + "/" + id, bearer(token("role:manage")), "{}"), 403, ErrorCode.FORBIDDEN);
            Response r = RealHttp.send(port, method, ROLES + "/" + id, bearer(adminToken()), "{}");
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(java.util.Set.of(r.header("Allow").split(",\\s*"))).containsExactlyInAnyOrder("PATCH");
        }
        for (String method : List.of("GET", "POST", "PATCH", "DELETE")) {
            for (String path : List.of(ROLES + "/" + id + "/x", ROLES + "/x/y")) {
                assertThat(RealHttp.send(port, method, path, bearer(adminToken()), "{}").status()).as(method + path).isIn(401, 403, 404);
            }
        }
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
        assertThat(roleCount()).isEqualTo(4);
        // Content-Type không phải JSON → 415, không đổi dữ liệu
        Map<String, String> text = bearer(adminToken());
        text.put("Content-Type", "text/plain");
        assertError(RealHttp.send(port, "PATCH", ROLES + "/" + id, text, "{\"name\":\"x\"}"), 415, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
    }

    /** XRU-25: GET /roles sau PATCH phản ánh giá trị mới; không lộ version/deletedAt ở bất kỳ response nào. */
    @Test
    void listReflectsUpdate() throws Exception {
        String id = seedRole();
        Response patched = update(id, "{\"name\":\"Order Supervisor\",\"isAssignable\":false}");
        Response list = RealHttp.send(port, "GET", ROLES, bearer(adminToken()), null);

        assertThat(list.status()).isEqualTo(200);
        JsonNode found = null;
        for (JsonNode n : json(list).path("data")) {
            if (id.equals(n.path("id").asText())) {
                found = n;
            }
        }
        assertThat(found).isNotNull();
        assertThat(found.path("name").asText()).isEqualTo("Order Supervisor");
        assertThat(found.path("isAssignable").asBoolean()).isFalse();
        assertThat(found.path("updatedAt").asText()).isEqualTo(json(patched).path("data").path("updatedAt").asText());
        assertThat(list.body()).doesNotContain("version").doesNotContain("deletedAt");
        assertThat(patched.body()).doesNotContain("version").doesNotContain("deletedAt");
    }

    /** XRU-27: PATCH /users/abc → 400 INVALID_UUID với thông điệp trung tính mới (hồi quy 0039-0042: mã/status không đổi). */
    @Test
    void userEndpointUsesNeutralInvalidUuidMessage() throws Exception {
        Response r = RealHttp.send(port, "PATCH", "/api/v1/users/abc", bearer(token("user:update")), "{\"status\":\"LOCKED\"}");

        assertError(r, 400, ErrorCode.INVALID_UUID);
        assertThat(json(r).path("error").path("message").asText()).isEqualTo("Mã định danh không đúng định dạng UUID");
    }

    /** XRU-30: tạo (POST) → sửa (PATCH, id lấy từ Location) → liệt kê; Location của 0044 vẫn đúng; code không đổi. */
    @Test
    void createThenUpdateThenList() throws Exception {
        Response created = RealHttp.send(port, "POST", ROLES, bearer(adminToken()),
                "{\"code\":\"FLOW_ROLE\",\"name\":\"Flow\",\"description\":\"Mô tả\"}");
        assertThat(created.status()).isEqualTo(201);
        String id = json(created).path("data").path("id").asText();
        assertThat(created.header("Location")).isEqualTo("/api/v1/roles/" + id);
        assertThat(((Number) row(id).get("version")).longValue()).isZero();

        Response patched = RealHttp.send(port, "PATCH", created.header("Location"), bearer(adminToken()),
                "{\"name\":\"Flow 2\",\"isAssignable\":false}");
        assertThat(patched.status()).isEqualTo(200);
        assertThat(json(patched).path("data").path("code").asText()).isEqualTo("FLOW_ROLE");
        assertThat(json(patched).path("data").path("name").asText()).isEqualTo("Flow 2");
        assertThat(json(patched).path("data").path("createdAt").asText()).isEqualTo(json(created).path("data").path("createdAt").asText());
        assertThat(Instant.parse(json(patched).path("data").path("updatedAt").asText()))
                .isAfterOrEqualTo(Instant.parse(json(created).path("data").path("updatedAt").asText()));
        assertThat(((Number) row(id).get("version")).longValue()).isEqualTo(1L);

        Response list = RealHttp.send(port, "GET", ROLES, bearer(adminToken()), null);
        assertThat(list.body()).contains("Flow 2").doesNotContain("\"Flow\"");
    }

    // ---------- hạ tầng, log (XRU-29, 31) ----------

    /** XRU-29: DB tạm thời không khả dụng khi kiểm vai trò → 503 đúng envelope, không lộ SQL/URL, log không chứa token; dữ liệu nguyên. */
    @Test
    void databaseFailureIs503WithoutLeaks() throws Exception {
        String id = seedRole();
        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host:5432/db password=hunter2"))
                .when(roleRepository).findByIdAndDeletedAtIsNull(any());
        String token = adminToken();

        Response r = patch(token, id, "{\"name\":\"x\"}");

        assertError(r, 503, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(r.body()).doesNotContain("secret-host").doesNotContain("hunter2").doesNotContain("jdbc");
        assertThat(logs.allText()).doesNotContain("hunter2").doesNotContain("secret-host").doesNotContain(token);
        assertThat(row(id).get("name")).isEqualTo("Order Manager");
    }

    /** XRU-31: log của lượt sửa thành công, no-op và lượt lỗi không chứa token, SQL, stack trace hay giá trị tên/mô tả. */
    @Test
    void logsAreClean() throws Exception {
        String id = seedRole();
        String token = adminToken();
        patch(token, id, "{\"name\":\"TênBímật\",\"description\":\"MôTảBímật\"}");
        patch(token, id, "{\"name\":\"TênBímật\"}");
        patch(token, id, "{\"name\":\"TênLỗi\",\"code\":\"x\"}");
        patch(token, UUID.randomUUID().toString(), "{\"name\":\"TênLỗi\"}");

        assertThat(logs.allText()).doesNotContain(token).doesNotContain("Bearer ").doesNotContain("select ").doesNotContain("update identity")
                .doesNotContain("TênBímật").doesNotContain("MôTảBímật").doesNotContain("TênLỗi");
        assertThat(logs.entries()).noneMatch(e -> e.thrown() != null);
    }
}
