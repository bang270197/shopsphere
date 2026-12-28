package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserSearchRepository;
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
import java.util.Collection;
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
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp thật cho {@code GET /api/v1/users} (ticket 0038, ADR 0024): ứng dụng đầy đủ + Postgres 16 thật + HTTP
 * thật ({@link RealHttp}, luôn gửi {@code X-Client-Message-Id} hợp lệ trừ khi dùng {@code sendExact}). Token ADMIN phát
 * bằng {@link JwtTokenService} với {@code perms} có {@code user:read} (quyền kiểm bằng claim, không tra DB); riêng một
 * test đăng nhập thật để chứng minh claim do hệ thống phát đủ quyền. Phủ UL-01..34; log truy cập chung ở test khác.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(UserListApiIntegrationTest.TestClockConfig.class)
class UserListApiIntegrationTest {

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

    private static final String USERS = "/api/v1/users";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String PASSWORD = "StrongPass123";
    private static final Instant T0 = Instant.parse("2026-12-20T08:30:00Z");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> ITEM_FIELDS = List.of("id", "username", "email", "status", "roles", "createdAt",
            "lastLoginAt");

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired RecordingCaptchaAnswerGenerator answers;
    @Autowired MutableClock clock;
    @Autowired JwtTokenService jwtTokens;
    @LocalServerPort int port;
    @MockitoSpyBean UserSearchRepository searchRepository;
    @MockitoSpyBean RoleRepository roleRepository;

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
        reset(searchRepository, roleRepository);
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

    private UUID insert(String username, String status, Instant createdAt, Instant lastLoginAt, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status, "
                + "created_at, last_login_at, locked_until, deleted_at) values (?, ?, ?, ?, 'Nguyễn Văn A', "
                + "'0912345678', ?, ?, ?, ?, ?)", id, username, username + "@example.com", encoder.encode(PASSWORD),
                status, Timestamp.from(createdAt), lastLoginAt == null ? null : Timestamp.from(lastLoginAt),
                "LOCKED".equals(status) ? Timestamp.from(createdAt.minusSeconds(60)) : null,
                deleted ? Timestamp.from(createdAt) : null);
        return id;
    }

    private UUID user(String username, Instant createdAt, String... roleCodes) {
        UUID id = insert(username, "ACTIVE", createdAt, null, false);
        for (String role : roleCodes) {
            assign(id, role);
        }
        return id;
    }

    private void assign(UUID userId, String role) {
        jdbc.update("insert into identity.user_roles (user_id, role_id) "
                + "select ?, id from identity.roles where code = ? and deleted_at is null", userId, role);
    }

    private String adminToken() {
        return jwtTokens.issue(UUID.randomUUID(), List.of("ADMIN"), List.of("user:read", "role:manage")).value();
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return h;
    }

    private Response list(String query) throws Exception {
        return RealHttp.send(port, "GET", USERS + query, bearer(adminToken()), null);
    }

    private static JsonNode json(Response r) throws Exception {
        return JSON.readTree(r.body());
    }

    private static List<String> usernames(Response r) throws Exception {
        List<String> names = new ArrayList<>();
        json(r).path("data").path("items").forEach(i -> names.add(i.path("username").asText()));
        return names;
    }

    private static JsonNode page(Response r) throws Exception {
        return json(r).path("data").path("pagination");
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

    // ---------- 200 (UL-01, 06, 17..19, 23, 24) ----------

    /** UL-01, UL-23, UL-24: ADMIN có user:read nhận 200, đúng bảy trường mỗi user, không trường nhạy cảm, no-store. */
    @Test
    void adminGets200WithContractFields() throws Exception {
        UUID id = insert("customer01", "ACTIVE", T0, T0.plusSeconds(3600), false);
        assign(id, "CUSTOMER");

        Response r = list("");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        JsonNode item = j.path("data").path("items").get(0);
        List<String> names = new ArrayList<>();
        item.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrderElementsOf(ITEM_FIELDS);
        assertThat(item.path("id").asText()).isEqualTo(id.toString());
        assertThat(item.path("username").asText()).isEqualTo("customer01");
        assertThat(item.path("email").asText()).isEqualTo("customer01@example.com");
        assertThat(item.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(item.path("roles")).hasSize(1);
        assertThat(item.path("roles").get(0).asText()).isEqualTo("CUSTOMER");
        assertThat(Instant.parse(item.path("createdAt").asText())).isEqualTo(T0);
        assertThat(Instant.parse(item.path("lastLoginAt").asText())).isEqualTo(T0.plusSeconds(3600));
        assertThat(j.path("data").fieldNames().next()).isEqualTo("items");
        assertThat(r.body()).doesNotContain("password").doesNotContain("failed_login").doesNotContain("failedLogin")
                .doesNotContain("locked").doesNotContain("deleted").doesNotContain("version").doesNotContain("$2")
                .doesNotContain("phone").doesNotContain("fullName").doesNotContain("updatedAt");
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
    }

    /** UL-01 (đầu-cuối): ADMIN đăng nhập thật, access token do hệ thống phát (perms đọc từ DB) đủ quyền; CUSTOMER thì 403. */
    @Test
    void realLoginTokensAdminOkCustomerForbidden() throws Exception {
        UUID adminId = insert("admin01", "ACTIVE", T0, null, false);
        assign(adminId, "ADMIN");
        UUID customerId = insert("customer01", "ACTIVE", T0.plusSeconds(1), null, false);
        assign(customerId, "CUSTOMER");

        Response ok = RealHttp.send(port, "GET", USERS, bearer(loginAccess("admin01")), null);
        Response denied = RealHttp.send(port, "GET", USERS, bearer(loginAccess("customer01")), null);

        assertThat(ok.status()).isEqualTo(200);
        assertThat(usernames(ok)).containsExactly("customer01", "admin01");
        assertError(denied, 403, ErrorCode.FORBIDDEN);
    }

    private String loginAccess(String username) throws Exception {
        Response r = RealHttp.send(port, "POST", LOGIN, Map.of("Content-Type", "application/json"),
                CaptchaTestSupport.loginJson(port, answers, username, PASSWORD));
        assertThat(r.status()).isEqualTo(200);
        return JSON.readTree(r.body()).path("data").path("accessToken").asText();
    }

    /** UL-06: không truyền query → page 0, size 20; khối pagination đủ sáu trường đúng kiểu. */
    @Test
    void defaultsAreFirstPageOfTwenty() throws Exception {
        for (int i = 0; i < 25; i++) {
            user(String.format("user%02d", i), T0.plusSeconds(i));
        }

        Response r = list("");

        JsonNode p = page(r);
        assertThat(json(r).path("data").path("items")).hasSize(20);
        assertThat(p.path("page").asInt()).isZero();
        assertThat(p.path("size").asInt()).isEqualTo(20);
        assertThat(p.path("totalElements").asLong()).isEqualTo(25);
        assertThat(p.path("totalPages").asInt()).isEqualTo(2);
        assertThat(p.path("hasNext").asBoolean()).isTrue();
        assertThat(p.path("hasPrevious").asBoolean()).isFalse();
        List<String> names = new ArrayList<>();
        p.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactly("page", "size", "totalElements", "totalPages", "hasNext", "hasPrevious");
        // Không N+1: vai trò của cả trang lấy bằng một truy vấn.
        verify(roleRepository, times(1)).findEffectiveCodesByUserIds(any(Collection.class));
    }

    /** UL-17, UL-18: user hai vai trò có đủ hai (sắp theo mã); user không vai trò có roles rỗng. */
    @Test
    void multipleRolesAndNoRoles() throws Exception {
        user("two", T0.plusSeconds(1), "STAFF", "CUSTOMER");
        user("zero", T0);

        Response r = list("");

        JsonNode items = json(r).path("data").path("items");
        assertThat(items.get(0).path("username").asText()).isEqualTo("two");
        assertThat(items.get(0).path("roles").get(0).asText()).isEqualTo("CUSTOMER");
        assertThat(items.get(0).path("roles").get(1).asText()).isEqualTo("STAFF");
        assertThat(items.get(1).path("roles").isArray()).isTrue();
        assertThat(items.get(1).path("roles")).isEmpty();
    }

    /** UL-19: chưa từng đăng nhập → lastLoginAt là null tường minh (khóa vẫn có mặt). */
    @Test
    void neverLoggedInHasNullLastLogin() throws Exception {
        user("fresh", T0);

        JsonNode item = json(list("")).path("data").path("items").get(0);

        assertThat(item.has("lastLoginAt")).isTrue();
        assertThat(item.path("lastLoginAt").isNull()).isTrue();
    }

    // ---------- xác thực và phân quyền (UL-02..05, UL-25) ----------

    /** UL-02: thiếu Authorization → 401 MISSING_ACCESS_TOKEN (cũng khi lược đồ sai). */
    @Test
    void missingTokenIs401() throws Exception {
        assertError(RealHttp.send(port, "GET", USERS, Map.of(), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(RealHttp.send(port, "GET", USERS, Map.of("Authorization", "Basic abc"), null), 401,
                ErrorCode.MISSING_ACCESS_TOKEN);
    }

    /** UL-03: Bearer rác, sai chữ ký, bị sửa → 401 INVALID_ACCESS_TOKEN. */
    @Test
    void garbageTokenIs401() throws Exception {
        String good = adminToken();
        for (String bad : new String[] {"garbage", "a.b.c", good + "x", good.substring(0, good.length() - 4) + "AAAA"}) {
            assertError(RealHttp.send(port, "GET", USERS, bearer(bad), null), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        }
    }

    /** UL-04: token hết hạn → 401 ACCESS_TOKEN_EXPIRED; refresh token dùng làm Bearer → UNSUPPORTED_TOKEN_TYPE. */
    @Test
    void expiredAndWrongTypeTokens() throws Exception {
        String token = adminToken();
        assertThat(RealHttp.send(port, "GET", USERS, bearer(token), null).status()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        assertError(RealHttp.send(port, "GET", USERS, bearer(token), null), 401, ErrorCode.ACCESS_TOKEN_EXPIRED);
        assertError(RealHttp.send(port, "GET", USERS, bearer("A".repeat(43)), null), 401,
                ErrorCode.UNSUPPORTED_TOKEN_TYPE);
    }

    /** UL-05: có token hợp lệ nhưng không có user:read → 403 FORBIDDEN dạng bao, không lộ dữ liệu user; 403 đến trước 400. */
    @Test
    void tokenWithoutUserReadIs403AndLeaksNothing() throws Exception {
        user("secretuser", T0, "CUSTOMER");
        for (List<String> perms : List.of(List.<String>of(), List.of("product:read"), List.of("role:manage"))) {
            String token = jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), perms).value();

            Response r = RealHttp.send(port, "GET", USERS, bearer(token), null);

            assertError(r, 403, ErrorCode.FORBIDDEN);
            assertThat(r.body()).doesNotContain("secretuser").doesNotContain("items");
        }
        String token = jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value();
        assertError(RealHttp.send(port, "GET", USERS + "?page=-1&status=FOO", bearer(token), null), 403,
                ErrorCode.FORBIDDEN);
    }

    /** UL-25: thiếu X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID, đến trước cả 401. */
    @Test
    void missingClientMessageIdIs400BeforeAuth() throws Exception {
        Response noToken = RealHttp.sendExact(port, "GET", USERS, Map.of(), null);
        Response withToken = RealHttp.sendExact(port, "GET", USERS, bearer(adminToken()), null);

        assertThat(noToken.status()).isEqualTo(400);
        assertThat(json(noToken).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
        assertThat(withToken.status()).isEqualTo(400);
        assertThat(json(withToken).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
    }

    /** Các method khác và đường dẫn con không được mở: vẫn bị từ chối. */
    @Test
    void otherMethodsAndSubPathsAreDenied() throws Exception {
        for (String method : new String[] {"POST", "PUT", "DELETE", "PATCH"}) {
            Response r = RealHttp.send(port, method, USERS, bearer(adminToken()), method.equals("DELETE") ? null : "{}");
            assertThat(r.status()).as(method).isEqualTo(405);
            assertThat(r.header("Allow")).isEqualTo("GET");
            assertThat(json(r).path("error").path("code").asText()).isEqualTo("METHOD_NOT_ALLOWED");
            assertThat(RealHttp.send(port, method, USERS, Map.of(), method.equals("DELETE") ? null : "{}").status())
                    .as(method + " no token").isEqualTo(401);
            assertThat(RealHttp.send(port, method, USERS, bearer(jwtTokens.issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value()),
                    method.equals("DELETE") ? null : "{}").status()).as(method + " customer").isEqualTo(403);
        }
        Response sub = RealHttp.send(port, "GET", USERS + "/" + UUID.randomUUID(), bearer(adminToken()), null);
        assertThat(sub.status()).isIn(401, 403, 404);
    }

    // ---------- validation (UL-07, 08, 13, 15, 24) ----------

    /** UL-07: page âm hoặc không phải số nguyên → 400 VALIDATION_ERROR, details chỉ có tên trường, không echo giá trị. */
    @ParameterizedTest
    @ValueSource(strings = {"-1", "abc", "1.5", "99999999999", "1e2", "0x1"})
    void invalidPageIs400(String value) throws Exception {
        Response r = list("?page=" + value);

        assertError(r, 400, ErrorCode.VALIDATION_ERROR);
        assertThat(json(r).path("error").path("details").has("page")).isTrue();
        assertThat(r.body()).doesNotContain(value.equals("-1") ? "\"-1\"" : value);
    }

    /** UL-08: size 0, 101, âm, không phải số → 400. */
    @ParameterizedTest
    @ValueSource(strings = {"0", "101", "-1", "abc", "1.5", "1000"})
    void invalidSizeIs400(String value) throws Exception {
        Response r = list("?size=" + value);

        assertError(r, 400, ErrorCode.VALIDATION_ERROR);
        assertThat(json(r).path("error").path("details").has("size")).isTrue();
    }

    /** Biên hợp lệ: size 1 và 100, page 0. */
    @Test
    void sizeBoundariesAreAccepted() throws Exception {
        for (int i = 0; i < 3; i++) {
            user("b" + i, T0.plusSeconds(i));
        }

        assertThat(page(list("?size=1")).path("totalPages").asInt()).isEqualTo(3);
        assertThat(page(list("?size=100&page=0")).path("size").asInt()).isEqualTo(100);
    }

    /** UL-13: status không hợp lệ (sai chữ, thường, DELETED, rỗng-ngoài-danh-sách) → 400. */
    @ParameterizedTest
    @ValueSource(strings = {"FOO", "active", "Active", "DELETED", "1", "ACTIVE,LOCKED"})
    void invalidStatusIs400(String value) throws Exception {
        Response r = list("?status=" + value);

        assertError(r, 400, ErrorCode.VALIDATION_ERROR);
        assertThat(json(r).path("error").path("details").has("status")).isTrue();
        assertThat(r.body()).doesNotContain("FOO");
    }

    /** Giả định đã ghi trong api-design: status/role rỗng hoặc chỉ khoảng trắng coi như không lọc (như keyword rỗng). */
    @Test
    void blankStatusAndRoleMeanNoFilter() throws Exception {
        user("someone", T0);

        for (String q : new String[] {"?status=", "?role=", "?status=&role=&keyword=", "?status=%20&role=%20"}) {
            assertThat(usernames(list(q))).as(q).containsExactly("someone");
        }
    }

    /** UL-15: role không hợp lệ → 400. */
    @ParameterizedTest
    @ValueSource(strings = {"FOO", "staff", "Admin", "ROOT", "1"})
    void invalidRoleIs400(String value) throws Exception {
        Response r = list("?role=" + value);

        assertError(r, 400, ErrorCode.VALIDATION_ERROR);
        assertThat(json(r).path("error").path("details").has("role")).isTrue();
    }

    // ---------- tìm kiếm và lọc (UL-09..12, 14, 16, 26..29, 34) ----------

    /** UL-09, UL-10, UL-11: keyword khớp username, email, không phân biệt hoa/thường. */
    @Test
    void keywordMatchesUsernameAndEmailCaseInsensitive() throws Exception {
        user("customer01", T0);
        user("other", T0.plusSeconds(1));

        assertThat(usernames(list("?keyword=customer01"))).containsExactly("customer01");
        assertThat(usernames(list("?keyword=example.com"))).containsExactly("other", "customer01");
        assertThat(usernames(list("?keyword=CUSTOMER01"))).containsExactly("customer01");
        assertThat(usernames(list("?keyword=Customer01"))).containsExactly("customer01");
        assertThat(usernames(list("?keyword=customer01%40EXAMPLE.com"))).containsExactly("customer01");
    }

    /** UL-12, UL-34: lọc status theo cột; LOCKED có locked_until đã hết hạn vẫn hiện. */
    @Test
    void statusFilterUsesColumn() throws Exception {
        insert("act", "ACTIVE", T0, null, false);
        insert("lck", "LOCKED", T0.plusSeconds(1), null, false);
        insert("dis", "DISABLED", T0.plusSeconds(2), null, false);

        assertThat(usernames(list("?status=LOCKED"))).containsExactly("lck");
        assertThat(usernames(list("?status=DISABLED"))).containsExactly("dis");
        assertThat(usernames(list("?status=ACTIVE"))).containsExactly("act");
        assertThat(json(list("?status=LOCKED")).path("data").path("items").get(0).path("status").asText())
                .isEqualTo("LOCKED");
    }

    /** UL-14: lọc role; user nhiều vai trò vẫn trả đủ vai trò của họ, không chỉ role đang lọc. */
    @Test
    void roleFilterReturnsFullRolesOfMatchedUsers() throws Exception {
        user("adm", T0, "ADMIN");
        user("stf", T0.plusSeconds(1), "STAFF");
        user("both", T0.plusSeconds(2), "STAFF", "CUSTOMER");
        user("cus", T0.plusSeconds(3), "CUSTOMER");

        Response r = list("?role=STAFF");

        assertThat(usernames(r)).containsExactly("both", "stf");
        assertThat(json(r).path("data").path("items").get(0).path("roles")).hasSize(2);
        assertThat(page(r).path("totalElements").asLong()).isEqualTo(2);
    }

    /** UL-16: user xóa mềm không xuất hiện, kể cả khi khớp keyword/status, và không vào tổng. */
    @Test
    void softDeletedUsersAreExcluded() throws Exception {
        user("live", T0);
        UUID gone = insert("gone", "ACTIVE", T0.plusSeconds(1), null, true);
        assign(gone, "CUSTOMER");

        assertThat(usernames(list(""))).containsExactly("live");
        Response byKeyword = list("?keyword=gone");
        assertThat(usernames(byKeyword)).isEmpty();
        assertThat(page(byKeyword).path("totalElements").asLong()).isZero();
        assertThat(usernames(list("?role=CUSTOMER&status=ACTIVE"))).isEmpty();
    }

    /** UL-20: không khớp ai → items rỗng, totalElements 0, totalPages 0, không có trang kế/trước. */
    @Test
    void noMatchHasZeroTotals() throws Exception {
        user("someone", T0);

        Response r = list("?keyword=khong-ai-khop");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("items").isArray()).isTrue();
        assertThat(json(r).path("data").path("items")).isEmpty();
        JsonNode p = page(r);
        assertThat(p.path("totalElements").asLong()).isZero();
        assertThat(p.path("totalPages").asInt()).isZero();
        assertThat(p.path("hasNext").asBoolean()).isFalse();
        assertThat(p.path("hasPrevious").asBoolean()).isFalse();
    }

    /** UL-21: page vượt trang cuối → 200, items rỗng, tổng đúng, hasPrevious true. */
    @Test
    void pageBeyondLastIsEmpty200() throws Exception {
        for (int i = 0; i < 3; i++) {
            user("u" + i, T0.plusSeconds(i));
        }

        Response r = list("?page=99");

        assertThat(r.status()).isEqualTo(200);
        assertThat(json(r).path("data").path("items")).isEmpty();
        JsonNode p = page(r);
        assertThat(p.path("page").asInt()).isEqualTo(99);
        assertThat(p.path("totalElements").asLong()).isEqualTo(3);
        assertThat(p.path("totalPages").asInt()).isEqualTo(1);
        assertThat(p.path("hasNext").asBoolean()).isFalse();
        assertThat(p.path("hasPrevious").asBoolean()).isTrue();
        assertThat(list("?page=2147483647").status()).isEqualTo(200);
    }

    /** UL-22: nhiều user cùng createdAt → id giảm dần, ổn định giữa các trang. */
    @Test
    void sameCreatedAtOrderedByIdDescStableAcrossPages() throws Exception {
        for (int i = 0; i < 9; i++) {
            insert("same" + i, "ACTIVE", T0, null, false);
        }
        List<String> expected = jdbc.queryForList("select id::text from identity.users order by created_at desc, id desc",
                String.class);

        List<String> collected = new ArrayList<>();
        for (int p = 0; p < 3; p++) {
            json(list("?size=4&page=" + p)).path("data").path("items").forEach(i -> collected.add(i.path("id").asText()));
        }

        assertThat(collected).containsExactlyElementsOf(expected);
        assertThat(collected).doesNotHaveDuplicates();
    }

    /** UL-26: {@code _} và {@code %} là ký tự thường; {@code %} không khớp tất cả. */
    @Test
    void likeCharactersAreLiteral() throws Exception {
        user("a_b", T0);
        user("axb", T0.plusSeconds(1));
        user("c%d", T0.plusSeconds(2));

        assertThat(usernames(list("?keyword=a_b"))).containsExactly("a_b");
        assertThat(usernames(list("?keyword=%25"))).containsExactly("c%d");
        assertThat(usernames(list("?keyword=_"))).containsExactly("a_b");
        assertThat(usernames(list("?keyword=%25%25"))).isEmpty();
        assertThat(usernames(list("?keyword=%5C"))).isEmpty();
    }

    /** UL-27: keyword được trim; rỗng/chỉ khoảng trắng coi như không có keyword. */
    @Test
    void keywordIsTrimmed() throws Exception {
        user("customer01", T0);
        user("other", T0.plusSeconds(1));

        Response padded = list("?keyword=%20customer01%20");

        assertThat(usernames(padded)).containsExactly("customer01");
        assertThat(usernames(list("?keyword=customer01"))).isEqualTo(usernames(padded));
        assertThat(usernames(list("?keyword="))).containsExactly("other", "customer01");
        assertThat(usernames(list("?keyword=%20%20"))).containsExactly("other", "customer01");
    }

    /** UL-35: keyword 100 ký tự → 200; 101 → 400 VALIDATION_ERROR (details nêu keyword, không echo); trim trước khi đếm. */
    @Test
    void keywordLengthCapIs100() throws Exception {
        user("someone", T0);
        String k100 = "a".repeat(100);
        String k101 = "a".repeat(101);

        assertThat(list("?keyword=" + k100).status()).isEqualTo(200);
        assertThat(list("?keyword=%20%20" + k100 + "%20%20").status()).isEqualTo(200);
        Response r = list("?keyword=" + k101);
        assertError(r, 400, ErrorCode.VALIDATION_ERROR);
        assertThat(json(r).path("error").path("details").has("keyword")).isTrue();
        assertThat(r.body()).doesNotContain(k101);
        assertError(list("?keyword=%20" + k101 + "%20"), 400, ErrorCode.VALIDATION_ERROR);
    }

    /** UL-28: vai trò xóa mềm hoặc liên kết đã thu hồi không có trong roles và không khớp role=. */
    @Test
    void deletedRoleOrRevokedAssignmentIsIgnored() throws Exception {
        UUID u = user("target", T0, "STAFF", "CUSTOMER");
        UUID revoked = user("revoked", T0.plusSeconds(1), "STAFF");
        jdbc.update("update identity.user_roles set deleted_at = now() where user_id = ?", revoked);

        Response beforeRoleDelete = list("?role=STAFF");
        assertThat(usernames(beforeRoleDelete)).containsExactly("target");

        jdbc.update("update identity.roles set deleted_at = now() where code = 'STAFF'");
        Response after = list("");

        assertThat(usernames(list("?role=STAFF"))).isEmpty();
        JsonNode target = null;
        for (JsonNode item : json(after).path("data").path("items")) {
            if (item.path("id").asText().equals(u.toString())) {
                target = item;
            }
        }
        assertThat(target).isNotNull();
        assertThat(target.path("roles")).hasSize(1);
        assertThat(target.path("roles").get(0).asText()).isEqualTo("CUSTOMER");
        assertThat(json(after).path("data").path("items").get(0).path("roles")).isEmpty();
    }

    /** UL-29: keyword + status + role áp dụng đồng thời (AND); tổng/trang đúng sau lọc. */
    @Test
    void combinedFiltersAreAnded() throws Exception {
        for (int i = 0; i < 5; i++) {
            UUID id = insert("cust" + i, i < 3 ? "LOCKED" : "ACTIVE", T0.plusSeconds(i), null, false);
            assign(id, "CUSTOMER");
        }
        UUID staff = insert("cust-staff", "LOCKED", T0.plusSeconds(10), null, false);
        assign(staff, "STAFF");
        UUID other = insert("other", "LOCKED", T0.plusSeconds(11), null, false);
        assign(other, "CUSTOMER");

        Response r = list("?keyword=cust&status=LOCKED&role=CUSTOMER&size=2");

        assertThat(usernames(r)).containsExactly("cust2", "cust1");
        JsonNode p = page(r);
        assertThat(p.path("totalElements").asLong()).isEqualTo(3);
        assertThat(p.path("totalPages").asInt()).isEqualTo(2);
        assertThat(p.path("hasNext").asBoolean()).isTrue();
        assertThat(p.path("hasPrevious").asBoolean()).isFalse();
        assertThat(usernames(list("?keyword=cust&status=LOCKED&role=CUSTOMER&size=2&page=1"))).containsExactly("cust0");
    }

    /** UL-30: 45 user, size 20 → ba trang 20/20/5, cờ đúng ở từng trang, không trùng không lọt. */
    @Test
    void fortyFiveUsersAcrossThreePages() throws Exception {
        for (int i = 0; i < 45; i++) {
            user(String.format("p%02d", i), T0.plusSeconds(i));
        }

        List<String> all = new ArrayList<>();
        boolean[] expectedNext = {true, true, false};
        boolean[] expectedPrev = {false, true, true};
        int[] sizes = {20, 20, 5};
        for (int p = 0; p < 3; p++) {
            Response r = list("?size=20&page=" + p);
            JsonNode pg = page(r);
            assertThat(pg.path("totalElements").asLong()).isEqualTo(45);
            assertThat(pg.path("totalPages").asInt()).isEqualTo(3);
            assertThat(pg.path("hasNext").asBoolean()).isEqualTo(expectedNext[p]);
            assertThat(pg.path("hasPrevious").asBoolean()).isEqualTo(expectedPrev[p]);
            assertThat(usernames(r)).hasSize(sizes[p]);
            all.addAll(usernames(r));
        }
        assertThat(all).doesNotHaveDuplicates().hasSize(45);
        assertThat(all.get(0)).isEqualTo("p44");
        assertThat(all.get(44)).isEqualTo("p00");
    }

    /** UL-31: sort/orderBy từ client bị bỏ qua, không lỗi SQL, thứ tự vẫn mặc định. */
    @Test
    void clientSortParametersAreIgnored() throws Exception {
        user("old", T0);
        user("new", T0.plusSeconds(10));
        List<String> expected = usernames(list(""));

        for (String q : new String[] {"?sort=password_hash", "?sort=username,asc", "?orderBy=username%3Bdrop%20table%20identity.users",
                "?sort=createdAt,asc&direction=ASC", "?sortBy=email"}) {
            Response r = list(q);
            assertThat(r.status()).as(q).isEqualTo(200);
            assertThat(usernames(r)).as(q).isEqualTo(expected).containsExactly("new", "old");
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isEqualTo(2);
    }

    /** Ký tự phá câu lệnh trong keyword chỉ là chuỗi tìm kiếm (tham số hóa): không lỗi, không khớp, bảng còn nguyên. */
    @Test
    void sqlMetaCharactersInKeywordAreHarmless() throws Exception {
        user("victim", T0);

        for (String k : new String[] {"'", "%27%20OR%201%3D1--", "%22%3B%20DROP%20TABLE%20identity.users%3B--", "%00"}) {
            assertThat(list("?keyword=" + k).status()).as(k).isIn(200, 400);
        }
        assertThat(usernames(list("?keyword=%27%20OR%201%3D1--"))).isEmpty();
        assertThat(usernames(list(""))).containsExactly("victim");
    }

    // ---------- hạ tầng (UL-32), log (UL-33) ----------

    /** UL-32: DB tạm thời lỗi → 503 SERVICE_UNAVAILABLE, lỗi khác → 500; không lộ chi tiết. */
    @Test
    void databaseFailuresAre503Or500WithoutDetails() throws Exception {
        user("someone", T0);

        doThrow(new DataAccessResourceFailureException("jdbc:postgresql://secret-host")).when(searchRepository)
                .findAll(any(Specification.class), any(Pageable.class));
        Response unavailable = list("?keyword=someone");
        assertError(unavailable, 503, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(unavailable.body()).doesNotContain("secret-host").doesNotContain("someone");
        assertThat(logs.allText()).doesNotContain("secret-host");

        doThrow(new IllegalStateException("boom: secret detail")).when(searchRepository)
                .findAll(any(Specification.class), any(Pageable.class));
        Response failed = list("");
        assertError(failed, 500, ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(failed.body()).doesNotContain("boom").doesNotContain("secret");

        reset(searchRepository);
        assertThat(list("").status()).isEqualTo(200);
    }

    /** UL-33: log không chứa access token, Authorization, email hay từ khóa; có userId trong MDC của lượt gọi hợp lệ. */
    @Test
    void logsNeverContainTokensEmailsOrKeyword() throws Exception {
        user("customer01", T0);
        UUID caller = UUID.randomUUID();
        String token = jwtTokens.issue(caller, List.of("ADMIN"), List.of("user:read")).value();
        String forbidden = jwtTokens.issue(UUID.randomUUID(), List.of(), List.of()).value();

        assertThat(RealHttp.send(port, "GET", USERS + "?keyword=customer01", bearer(token), null).status()).isEqualTo(200);
        assertThat(RealHttp.send(port, "GET", USERS, bearer(forbidden), null).status()).isEqualTo(403);
        RealHttp.send(port, "GET", USERS, bearer(token.substring(0, 20) + "x.y.z"), null);
        RealHttp.send(port, "GET", USERS + "?page=abc&status=FOO", bearer(token), null);
        clock.advance(Duration.ofMinutes(16));
        RealHttp.send(port, "GET", USERS, bearer(token), null);

        String text = logs.allText();
        assertThat(text).doesNotContain(token).doesNotContain(forbidden).doesNotContain(token.split("\\.")[1])
                .doesNotContainIgnoringCase("Bearer ").doesNotContain("Authorization")
                .doesNotContain("customer01").doesNotContain("@example.com").doesNotContain("FOO");
        assertThat(logs.entries().stream().filter(e -> caller.toString().equals(e.context().get("userId"))))
                .as("lượt gọi hợp lệ phải có dòng log mang userId").isNotEmpty();
    }
}
