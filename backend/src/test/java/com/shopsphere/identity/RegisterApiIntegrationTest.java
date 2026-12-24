package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static com.shopsphere.support.TestClientMessageId.get;
import static com.shopsphere.support.TestClientMessageId.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRoleRepository;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.RealHttp;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp thật cho {@code POST /api/v1/auth/register} (ticket 0028): ứng dụng đầy đủ + Postgres 16 thật
 * (Testcontainers), không transactional và dọn dữ liệu sau mỗi test. Phủ luồng thành công, mọi lỗi 400/409/500,
 * bảo mật, rollback, đồng thời (HTTP thật) và {@code Accept} bất kỳ.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class RegisterApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String URL = "/api/v1/auth/register";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @LocalServerPort int port;
    @MockitoSpyBean UserRoleRepository userRoleRepository;
    @MockitoSpyBean SecurityEventRepository securityEventRepository;

    private LogCapture logs;

    /** Xóa dữ liệu đăng ký và gắn bộ ghi log để test kiểm nội dung log. */
    @BeforeEach
    void clean() {
        wipe();
        logs = new LogCapture();
    }

    /** Gỡ bộ ghi log, trả vai trò CUSTOMER về trạng thái gốc (test có thể sửa) và dọn dữ liệu. */
    @AfterEach
    void restore() {
        logs.close();
        jdbc.update("update identity.roles set code='CUSTOMER', deleted_at=null, is_assignable=true "
                + "where is_system and name='Khách hàng'");
        wipe();
    }

    /** Xóa sự kiện bảo mật, gán vai trò và người dùng (theo thứ tự khóa ngoại). */
    private void wipe() {
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
    }

    // ---------- helpers ----------

    /** Body đăng ký hợp lệ mẫu (customer01, StrongPass123, Nguyễn Văn A...). */
    private static Map<String, Object> valid() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("username", "customer01");
        m.put("email", "customer01@example.com");
        m.put("password", "StrongPass123");
        m.put("confirmPassword", "StrongPass123");
        m.put("fullName", "Nguyễn Văn A");
        m.put("phone", "0912345678");
        return m;
    }

    /** Body hợp lệ mẫu có ghi đè các cặp {@code khóa, giá trị} (null xóa giá trị thành JSON null). */
    private static Map<String, Object> with(Object... kv) {
        Map<String, Object> m = valid();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    /** Gửi body (Map → JSON) tới endpoint đăng ký qua MockMvc kèm {@code User-Agent} cố định. */
    private ResultActions register(Map<String, Object> body) throws Exception {
        return mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).header("User-Agent", "JUnit-Agent/1.0")
                .content(JSON.writeValueAsString(body)));
    }

    /** Đếm số dòng của bảng trong schema {@code identity}. */
    private int count(String table) {
        return jdbc.queryForObject("select count(*) from identity." + table, Integer.class);
    }

    /** Khẳng định phản hồi lỗi đúng mã HTTP, dạng bao ({@code success=false}, {@code error.code}, {@code details} là map). */
    private void assertError(ResultActions r, int status, String code) throws Exception {
        r.andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(code))
                .andExpect(jsonPath("$.error.message").isNotEmpty())
                .andExpect(jsonPath("$.error.details").isMap())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    /** Chèn thẳng một người dùng đã xóa mềm để thử trùng username/email với tài khoản đã xóa. */
    private void insertDeletedUser(String username, String email) {
        jdbc.update("insert into identity.users(username,email,password_hash,full_name,phone,status,deleted_at) "
                + "values (?,?,'x','Đã xóa','0912345678','ACTIVE',now())", username, email);
    }

    /** POST qua HTTP thật tới cổng ngẫu nhiên của ứng dụng; trả {@code status|Content-Type|body}. */
    private String rawPost(String accept, String body) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        if (accept != null) {
            headers.put("Accept", accept);
        }
        // 127.0.0.1 tường minh + báo lỗi rõ khi phản hồi không do ứng dụng này trả (ticket 0030, việc 9).
        RealHttp.Response r = RealHttp.send(port, "POST", URL, headers, body);
        return r.status() + "|" + (r.header("Content-Type") == null ? "" : r.header("Content-Type")) + "|" + r.body();
    }

    // ---------- 201: thành công (TC-01..TC-07) ----------

    /** TC-01, TC-02, TC-06: 201, đúng dạng bao, không lộ bí mật, không cookie/token. */
    @Test
    void successReturnsEnvelopeWithoutSecrets() throws Exception {
        String body = register(valid()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(org.hamcrest.Matchers.matchesPattern("[0-9a-f-]{36}")))
                .andExpect(jsonPath("$.data.username").value("customer01"))
                .andExpect(jsonPath("$.data.email").value("customer01@example.com"))
                .andExpect(jsonPath("$.data.fullName").value("Nguyễn Văn A"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.data.roles.length()").value(1))
                .andExpect(jsonPath("$.data.createdAt")
                        .value(org.hamcrest.Matchers.matchesPattern("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d\\.\\d{3}Z")))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.error").doesNotExist())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().doesNotExist("Authorization"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("password", "Password", "phone", "0912345678", "token", "$2");
        // Không tự đăng nhập: endpoint cần xác thực vẫn 401.
        assertError(mvc.perform(get("/api/v1/anything")), 401, "UNAUTHORIZED");
    }

    /** TC-03, TC-04, TC-05: dữ liệu trong DB đúng. */
    @Test
    void successPersistsUserRoleAndEvent() throws Exception {
        register(with("password", " S3cret Pass ", "confirmPassword", " S3cret Pass ")).andExpect(status().isCreated());

        Map<String, Object> u = jdbc.queryForMap("select * from identity.users");
        assertThat(u.get("status")).isEqualTo("ACTIVE");
        assertThat(u.get("failed_login_attempts")).isEqualTo(0);
        assertThat(u.get("locked_until")).isNull();
        assertThat(u.get("deleted_at")).isNull();
        assertThat(u.get("password_changed_at")).isNotNull();
        String hash = (String) u.get("password_hash");
        assertThat(hash).startsWith("$2").hasSize(60).doesNotContain("S3cret");
        assertThat(encoder.matches(" S3cret Pass ", hash)).isTrue(); // TC-29: không trim
        assertThat(encoder.matches("S3cret Pass", hash)).isFalse();
        Instant created = ((java.sql.Timestamp) u.get("created_at")).toInstant();
        Instant changed = ((java.sql.Timestamp) u.get("password_changed_at")).toInstant();
        assertThat(Duration.between(created, changed).abs()).isLessThan(Duration.ofSeconds(5));

        List<Map<String, Object>> roles = jdbc.queryForList(
                "select r.code, ur.assigned_by, ur.assigned_at, ur.deleted_at from identity.user_roles ur "
                        + "join identity.roles r on r.id = ur.role_id where ur.user_id = ?", u.get("id"));
        assertThat(roles).hasSize(1);
        assertThat(roles.get(0).get("code")).isEqualTo("CUSTOMER");
        assertThat(roles.get(0).get("assigned_by")).isNull();
        assertThat(roles.get(0).get("assigned_at")).isNotNull();
        assertThat(roles.get(0).get("deleted_at")).isNull();

        List<Map<String, Object>> ev = jdbc.queryForList(
                "select event_type, result, user_id, actor_user_id, ip_address, user_agent, metadata::text as md, "
                        + "description from identity.user_security_events");
        assertThat(ev).hasSize(1);
        Map<String, Object> e = ev.get(0);
        assertThat(e.get("event_type")).isEqualTo("USER_REGISTERED");
        assertThat(e.get("result")).isEqualTo("SUCCESS");
        assertThat(e.get("user_id")).isEqualTo(u.get("id"));
        assertThat(e.get("actor_user_id")).isNull();
        assertThat(e.get("ip_address")).isEqualTo("127.0.0.1");
        assertThat(e.get("user_agent")).isEqualTo("JUnit-Agent/1.0");
        // Phase 3 (0030): metadata luôn có clientMessageId của request (mã hợp lệ do trợ giúp test gửi kèm).
        var metadata = JSON.readTree((String) e.get("md"));
        assertThat(metadata.get("role").asText()).isEqualTo("CUSTOMER");
        assertThat(metadata.get("clientMessageId").asText()).matches("testuser-[0-9]{17}");
        assertThat(metadata.size()).isEqualTo(2);
        assertThat(e.toString()).doesNotContain("customer01", "0912345678", "S3cret");
    }

    /** TC-05: user-agent dài bị cắt còn 500 ký tự. */
    @Test
    void longUserAgentIsTruncatedTo500() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).header("User-Agent", "u".repeat(900))
                .content(JSON.writeValueAsString(valid()))).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select length(user_agent) from identity.user_security_events", Integer.class))
                .isEqualTo(500);
    }

    /** TC-07: cắt khoảng trắng, giữ hoa/thường. */
    @Test
    void trimsButKeepsCase() throws Exception {
        register(with("username", " Customer01 ", "email", " Customer@Example.com ", "fullName", " Nguyễn Văn A ",
                "phone", " 0912345678 ")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.username").value("Customer01"))
                .andExpect(jsonPath("$.data.email").value("Customer@Example.com"))
                .andExpect(jsonPath("$.data.fullName").value("Nguyễn Văn A"));
        assertThat(jdbc.queryForObject("select phone from identity.users", String.class)).isEqualTo("0912345678");
        assertThat(jdbc.queryForObject("select username from identity.users", String.class)).isEqualTo("Customer01");
    }

    /** TC-12, TC-15, TC-22, TC-24, TC-26, TC-30, TC-35: các giá trị biên hợp lệ đều 201. */
    @ParameterizedTest
    @MethodSource("validBoundaryBodies")
    void boundaryValuesAreAccepted(String label, Map<String, Object> body) throws Exception {
        register(body).andExpect(status().isCreated());
    }

    /** Các body ở biên hợp lệ (độ dài username/email/mật khẩu/fullName) cho test tham số hóa. */
    static Stream<Arguments> validBoundaryBodies() {
        String domain = "@" + "d".repeat(60) + "." + "e".repeat(60) + ".com";
        String email255 = "a".repeat(255 - domain.length()) + domain;
        String pw72 = "a".repeat(72);
        String pwUni = "€".repeat(20);
        return Stream.of(
                Arguments.of("username 4", with("username", "ab12", "email", "u1@x.com")),
                Arguments.of("username 50", with("username", "a".repeat(50), "email", "u2@x.com")),
                Arguments.of("underscore", with("username", "customer_01", "email", "u3@x.com")),
                Arguments.of("dot", with("username", "customer.01", "email", "u4@x.com")),
                Arguments.of("email 255", with("email", email255)),
                Arguments.of("email upper", with("email", "User@example.com")),
                Arguments.of("email gmail", with("email", "user@gmail.com")),
                Arguments.of("pw 8", with("password", "12345678", "confirmPassword", "12345678")),
                Arguments.of("pw 72 bytes", with("password", pw72, "confirmPassword", pw72)),
                Arguments.of("pw unicode", with("password", pwUni, "confirmPassword", pwUni)),
                Arguments.of("fullName 150", with("fullName", "a".repeat(150))));
    }

    /** TC-31: mật khẩu Unicode hợp lệ được băm và khớp lại được. */
    @Test
    void unicodePasswordMatchesAfterRegistration() throws Exception {
        String pw = "€".repeat(20);
        register(with("password", pw, "confirmPassword", pw)).andExpect(status().isCreated());
        assertThat(encoder.matches(pw, jdbc.queryForObject("select password_hash from identity.users", String.class)))
                .isTrue();
    }

    /** TC-37: hai tài khoản cùng số điện thoại. */
    @Test
    void phoneIsNotUnique() throws Exception {
        register(valid()).andExpect(status().isCreated());
        register(with("username", "customer02", "email", "c2@example.com")).andExpect(status().isCreated());
        assertThat(count("users")).isEqualTo(2);
    }

    // ---------- 400 validation ----------

    /** Giá trị sai của từng trường (nhãn, body, tên trường lỗi dự kiến) cho test tham số hóa. */
    static Stream<Arguments> invalidFields() {
        String domain = "@" + "d".repeat(60) + "." + "e".repeat(60) + ".com";
        String email256 = "a".repeat(256 - domain.length()) + domain;
        List<Arguments> l = new ArrayList<>();
        for (String v : new String[] {"cus", "a".repeat(51), "customer 01", "cus@01", "user-name", "tên_dùng", "a\tb12",
                "_user1", "user1.", "..user", "....", "Admin", "ROOT", "Support", "ShopSphere", "staff", "system",
                "administrator", "", "   "}) {
            l.add(Arguments.of("username", v, "username"));
        }
        l.add(Arguments.of("username", null, "username"));
        for (String v : new String[] {"user@", "user@localhost", "a b@x.com", "@x.com", "user@@x.com", "user.x.com",
                email256, "", "   "}) {
            l.add(Arguments.of("email", v, "email"));
        }
        l.add(Arguments.of("email", null, "email"));
        for (String v : new String[] {"", "   "}) {
            l.add(Arguments.of("fullName", v, "fullName"));
        }
        l.add(Arguments.of("fullName", null, "fullName"));
        l.add(Arguments.of("fullName", "a".repeat(151), "fullName"));
        for (String v : new String[] {"091234567", "09123456789", "1912345678", "09123456a8", "0912 345 678", ""}) {
            l.add(Arguments.of("phone", v, "phone"));
        }
        l.add(Arguments.of("phone", null, "phone"));
        return l.stream();
    }

    /** TC-11, 13, 14, 16, 17, 21, 22, 23, 34, 35, 36: lỗi từng trường → 400 VALIDATION_ERROR, không tạo user. */
    @ParameterizedTest
    @MethodSource("invalidFields")
    void invalidFieldIsRejected(String field, String value, String detailKey) throws Exception {
        ResultActions r = register(with(field, value));
        assertError(r, 400, "VALIDATION_ERROR");
        r.andExpect(jsonPath("$.error.details." + detailKey).isNotEmpty());
        if (value != null && value.length() > 3) {
            assertThat(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain(value);
        }
        assertThat(count("users")).isZero();
    }

    /** TC-25, 30, 31, 32: lỗi mật khẩu → details.password hoặc details.confirmPassword. */
    @Test
    void passwordRulesAreEnforced() throws Exception {
        for (String pw : new String[] {"1234567", "a".repeat(73), "€".repeat(30)}) {
            ResultActions r = register(with("password", pw, "confirmPassword", pw));
            assertError(r, 400, "VALIDATION_ERROR");
            r.andExpect(jsonPath("$.error.details.password").isNotEmpty());
            assertThat(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain(pw);
        }
        assertError(register(with("password", null)), 400, "VALIDATION_ERROR");
        assertError(register(with("confirmPassword", null)), 400, "VALIDATION_ERROR");
        assertThat(count("users")).isZero();
    }

    /** TC-27: các trường hợp lệ nhưng lệch mật khẩu → PASSWORD_MISMATCH. */
    @Test
    void mismatchedPasswordIsReportedAfterStructureIsValid() throws Exception {
        assertError(register(with("confirmPassword", "StrongPass124")), 400, "PASSWORD_MISMATCH");
        assertError(register(with("password", " Pass1234 ", "confirmPassword", "Pass1234")), 400, "PASSWORD_MISMATCH");
        assertThat(count("users")).isZero();
    }

    /** TC-28: lỗi cấu trúc đi trước PASSWORD_MISMATCH. */
    @Test
    void structuralErrorBeatsMismatch() throws Exception {
        assertError(register(with("username", "cus", "confirmPassword", "different")), 400, "VALIDATION_ERROR");
    }

    /** TC-38, TC-39: trường lạ bị từ chối, không bao giờ cấp ADMIN. */
    @ParameterizedTest
    @ValueSource(strings = {"roles", "role", "status", "id", "deletedAt"})
    void unknownFieldsAreRejected(String field) throws Exception {
        Object value = field.equals("roles") ? List.of("ADMIN") : "ADMIN";
        assertError(register(with(field, value)), 400, "VALIDATION_ERROR");
        assertThat(count("users")).isZero();
        assertThat(count("user_roles")).isZero();
    }

    /** TC-40, TC-41, TC-44: JSON sai, body rỗng, sai media type, sai method. */
    @Test
    void malformedRequestsUseEnvelope() throws Exception {
        assertError(mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{nope")), 400,
                "VALIDATION_ERROR");
        assertError(mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("")), 400,
                "VALIDATION_ERROR");
        assertError(mvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content("hi")), 415,
                "UNSUPPORTED_MEDIA_TYPE");
        // Chỉ POST được mở: các method khác bị chuỗi bảo mật chặn (401) trước khi tới MVC.
        assertError(mvc.perform(get(URL)), 401, "UNAUTHORIZED");
    }

    // ---------- Phase 2 (ticket 0028): fullName, JSON chặt, bảo mật, IP ----------

    /** Gửi chuỗi JSON thô (để dựng khóa trùng, dữ liệu thừa, kiểu sai). */
    private ResultActions registerRaw(String json) throws Exception {
        return mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    /** TC-53: fullName chứa NUL, xuống dòng, tab, ký tự điều khiển: 400 details.fullName, không 500, không tạo user. */
    @ParameterizedTest
    @ValueSource(strings = {"A\u0000B", "\u0000", "A\nB", "A\tB", "A\rB", "A\u0007B", "A\u007fB"})
    void fullNameWithControlCharactersIsRejected(String fullName) throws Exception {
        ResultActions r = register(with("fullName", fullName));
        assertError(r, 400, "VALIDATION_ERROR");
        r.andExpect(jsonPath("$.error.details.fullName").isNotEmpty());
        assertThat(count("users")).isZero();
        assertThat(logs.entries()).noneMatch(e -> e.thrown() != null);
    }

    /** TC-54: đếm theo code point: 150 emoji được, 151 bị từ chối; chữ có dấu và ký tự ghép được chấp nhận. */
    @Test
    void fullNameIsCountedInCodePoints() throws Exception {
        register(with("fullName", "😀".repeat(150))).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select full_name from identity.users", String.class))
                .isEqualTo("😀".repeat(150));
        wipe();
        ResultActions r = register(with("fullName", "😀".repeat(151)));
        assertError(r, 400, "VALIDATION_ERROR");
        r.andExpect(jsonPath("$.error.details.fullName").isNotEmpty());
        wipe();
        register(with("fullName", "Nguye\u0302\u0303n Va\u0306n A")).andExpect(status().isCreated());
    }

    /** NUL trong mật khẩu: 400 details.password (không băm, không 500, không lộ mật khẩu). */
    @Test
    void passwordWithNulIsRejected() throws Exception {
        String pw = "abcd\u0000efghij";
        ResultActions r = register(with("password", pw, "confirmPassword", pw));
        assertError(r, 400, "VALIDATION_ERROR");
        r.andExpect(jsonPath("$.error.details.password").isNotEmpty());
        assertThat(count("users")).isZero();
    }

    /** TC-55: kiểu JSON sai ở trường chuỗi không bị ép thành chuỗi: số, boolean, mảng, đối tượng, null-ish. */
    @ParameterizedTest
    @ValueSource(strings = {
            "\"password\":12345678", "\"confirmPassword\":12345678", "\"username\":true", "\"fullName\":1",
            "\"fullName\":1.5", "\"email\":false", "\"phone\":912345678", "\"fullName\":[\"A\"]",
            "\"fullName\":{\"a\":1}", "\"username\":[]"})
    void scalarCoercionIsDisabled(String override) throws Exception {
        String key = override.substring(0, override.indexOf(':'));
        StringBuilder sb = new StringBuilder("{");
        valid().forEach((k, v) -> {
            if (!("\"" + k + "\"").equals(key)) {
                sb.append('"').append(k).append("\":\"").append(v).append("\",");
            }
        });
        sb.append(override).append('}');
        assertError(registerRaw(sb.toString()), 400, "VALIDATION_ERROR");
        assertThat(count("users")).isZero();
    }

    /** TC-56: khóa JSON trùng và dữ liệu thừa sau JSON bị từ chối. */
    @Test
    void duplicateKeysAndTrailingTokensAreRejected() throws Exception {
        String ok = JSON.writeValueAsString(valid());
        String dup = ok.substring(0, ok.length() - 1) + ",\"username\":\"other_name\"}";
        assertError(registerRaw(dup), 400, "VALIDATION_ERROR");
        assertError(registerRaw(ok + "xyz"), 400, "VALIDATION_ERROR");
        assertError(registerRaw(ok + " {}"), 400, "VALIDATION_ERROR");
        assertThat(count("users")).isZero();
        registerRaw(ok + "  \n").andExpect(status().isCreated()); // khoảng trắng sau JSON vẫn hợp lệ
    }

    /**
     * TC-57: chỉ đúng POST /api/v1/auth/register được mở; đường dẫn khác dưới /auth vẫn 401 ({@code /auth/login} đã được mở ở ticket 0031 nên bỏ khỏi danh sách). Hành vi ghi nhận cho
     * {@code /api/v1/auth/register/} (có dấu / cuối): 401, vì {@code requestMatchers} không khớp đường dẫn có / cuối.
     */
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/auth/anything", "/api/v1/auth", "/api/v1/auth/register2",
            "/api/v1/auth/register/x", "/api/v1/auth/register/"})
    void onlyRegisterUnderAuthIsOpen(String path) throws Exception {
        assertError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(valid()))), 401, "UNAUTHORIZED");
        assertThat(count("users")).isZero();
    }

    /** TC-58: so khớp mật khẩu phân biệt hoa/thường. */
    @Test
    void passwordMatchIsCaseSensitive() throws Exception {
        assertError(register(with("password", "Password1", "confirmPassword", "password1")), 400,
                "PASSWORD_MISMATCH");
        assertThat(count("users")).isZero();
    }

    /** TC-59: X-Forwarded-For và các header tương tự bị bỏ qua; IP lưu là địa chỉ nguồn thật (getRemoteAddr). */
    @Test
    void forwardedHeadersAreIgnoredForTheEventIp() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).header("X-Forwarded-For", "203.0.113.9")
                .header("X-Real-IP", "203.0.113.10").header("Forwarded", "for=203.0.113.11")
                .with(request -> {
                    request.setRemoteAddr("198.51.100.7");
                    return request;
                }).content(JSON.writeValueAsString(valid()))).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select ip_address from identity.user_security_events", String.class))
                .isEqualTo("198.51.100.7");
    }

    // ---------- 409 ----------

    /** TC-08, TC-09, TC-18, TC-19, TC-43. */
    @Test
    void duplicatesAreRejectedCaseInsensitively() throws Exception {
        register(with("username", "Customer01", "email", "User@example.com")).andExpect(status().isCreated());
        assertError(register(with("username", "Customer01", "email", "other@example.com")), 409,
                "USERNAME_ALREADY_EXISTS");
        assertError(register(with("username", "customer01", "email", "other@example.com")), 409,
                "USERNAME_ALREADY_EXISTS");
        assertError(register(with("username", "CUSTOMER01", "email", "other@example.com")), 409,
                "USERNAME_ALREADY_EXISTS");
        assertError(register(with("username", "another01", "email", "user@example.com")), 409, "EMAIL_ALREADY_EXISTS");
        assertError(register(with("username", "another01", "email", "USER@EXAMPLE.COM")), 409, "EMAIL_ALREADY_EXISTS");
        assertError(register(with("username", "customer01", "email", "user@example.com")), 409,
                "USERNAME_ALREADY_EXISTS");
        assertThat(count("users")).isEqualTo(1);
        assertThat(count("user_roles")).isEqualTo(1);
        assertThat(count("user_security_events")).isEqualTo(1); // không audit thất bại
    }

    /** TC-10, TC-20: tài khoản đã xóa mềm vẫn chiếm username/email. */
    @Test
    void softDeletedAccountsStillBlock() throws Exception {
        insertDeletedUser("Customer01", "a@x.com");
        assertError(register(with("username", "customer01")), 409, "USERNAME_ALREADY_EXISTS");
        assertError(register(with("username", "fresh_name", "email", "A@X.com")), 409, "EMAIL_ALREADY_EXISTS");
        assertThat(count("users")).isEqualTo(1);
    }

    // ---------- 500 + rollback ----------

    /** TC-46: role CUSTOMER bị xóa mềm / đổi mã (thiếu) / không gán được → 500, không tạo user, có log lỗi. */
    @Test
    void misconfiguredCustomerRoleIsA500WithoutUser() throws Exception {
        String[] breakers = {"deleted_at = now()", "code = 'CUSTOMER_X'", "is_assignable = false"};
        for (String breaker : breakers) {
            jdbc.update("update identity.roles set code='CUSTOMER', deleted_at=null, is_assignable=true "
                    + "where is_system and name='Khách hàng'");
            jdbc.update("update identity.roles set " + breaker + " where is_system and name='Khách hàng'");
            ResultActions r = register(valid());
            assertError(r, 500, "INTERNAL_SERVER_ERROR");
            assertThat(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .doesNotContain("CUSTOMER", "role");
            assertThat(count("users")).isZero();
        }
        assertThat(logs.entries()).anyMatch(e -> e.level().isMoreSpecificThan(org.apache.logging.log4j.Level.ERROR));
    }

    /** TC-47: gán role lỗi → rollback toàn bộ. */
    @Test
    void roleAssignmentFailureRollsEverythingBack() throws Exception {
        doThrow(new IllegalStateException("boom")).when(userRoleRepository).save(any());
        assertError(register(valid()), 500, "INTERNAL_SERVER_ERROR");
        assertThat(count("users")).isZero();
        assertThat(count("user_roles")).isZero();
        assertThat(count("user_security_events")).isZero();
    }

    /** TC-48: ghi sự kiện lỗi → rollback toàn bộ. */
    @Test
    void eventFailureRollsEverythingBack() throws Exception {
        doThrow(new IllegalStateException("boom")).when(securityEventRepository).save(any());
        assertError(register(valid()), 500, "INTERNAL_SERVER_ERROR");
        assertThat(count("users")).isZero();
        assertThat(count("user_roles")).isZero();
        assertThat(count("user_security_events")).isZero();
    }

    // ---------- đồng thời (HTTP thật) ----------

    /** Gửi các body đồng thời bằng HTTP thật (cổng đồng bộ hóa) và trả danh sách kết quả {@code rawPost}. */
    private List<String> runParallel(List<Map<String, Object>> bodies) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(bodies.size());
        CountDownLatch ready = new CountDownLatch(bodies.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        for (Map<String, Object> b : bodies) {
            Callable<String> task = () -> {
                ready.countDown();
                go.await();
                return rawPost("application/json", JSON.writeValueAsString(b));
            };
            futures.add(pool.submit(task));
        }
        ready.await();
        go.countDown();
        List<String> out = new ArrayList<>();
        for (Future<String> f : futures) {
            out.add(f.get());
        }
        pool.shutdown();
        return out;
    }

    /** Đếm kết quả bắt đầu bằng tiền tố (ví dụ mã HTTP) trong danh sách. */
    private static long countOf(List<String> results, String prefix) {
        return results.stream().filter(r -> r.startsWith(prefix)).count();
    }

    /** TC-49: 10 request cùng username. */
    @Test
    void parallelSameUsernameCreatesExactlyOne() throws Exception {
        List<Map<String, Object>> bodies = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            bodies.add(with("email", "same" + i + "@example.com"));
        }
        List<String> r = runParallel(bodies);
        assertThat(countOf(r, "201|")).isEqualTo(1);
        assertThat(r.stream().filter(x -> x.startsWith("409|") && x.contains("USERNAME_ALREADY_EXISTS")).count())
                .isEqualTo(9);
        assertThat(count("users")).isEqualTo(1);
        assertThat(count("user_roles")).isEqualTo(1);
        assertThat(count("user_security_events")).isEqualTo(1);
    }

    /** TC-50: 10 request cùng email khác hoa/thường. */
    @Test
    void parallelSameEmailDifferentCaseCreatesExactlyOne() throws Exception {
        List<Map<String, Object>> bodies = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            bodies.add(with("username", "parallel" + i, "email", i % 2 == 0 ? "Dup@Example.com" : "dup@example.com"));
        }
        List<String> r = runParallel(bodies);
        assertThat(countOf(r, "201|")).isEqualTo(1);
        assertThat(r.stream().filter(x -> x.startsWith("409|") && x.contains("EMAIL_ALREADY_EXISTS")).count())
                .isEqualTo(9);
        assertThat(count("users")).isEqualTo(1);
        assertThat(count("user_roles")).isEqualTo(1);
        assertThat(count("user_security_events")).isEqualTo(1);
    }

    /** TC-51: 20 đăng ký khác nhau song song đều thành công. */
    @Test
    void twentyDistinctParallelRegistrationsAllSucceed() throws Exception {
        List<Map<String, Object>> bodies = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            bodies.add(with("username", "user_" + i + "_x", "email", "p" + i + "@example.com"));
        }
        List<String> r = runParallel(bodies);
        assertThat(countOf(r, "201|")).isEqualTo(20);
        assertThat(count("users")).isEqualTo(20);
        assertThat(count("user_roles")).isEqualTo(20);
        assertThat(count("user_security_events")).isEqualTo(20);
    }

    // ---------- Accept bất kỳ, log ----------

    /** Accept bất kỳ vẫn ra JSON đúng dạng bao (thành công và lỗi). */
    @Test
    void anyAcceptHeaderStillYieldsJsonEnvelope() throws Exception {
        int i = 0;
        for (String accept : new String[] {"application/xml", "text/plain", "text/html", "*/*", "garbage", null}) {
            Map<String, Object> ok = with("username", "accept" + i, "email", "acc" + i + "@example.com");
            String created = rawPost(accept, JSON.writeValueAsString(ok));
            assertThat(created).startsWith("201|application/json");
            JsonNode node = JSON.readTree(created.substring(created.indexOf('|', 4) + 1));
            assertThat(node.get("success").asBoolean()).isTrue();
            String bad = rawPost(accept, JSON.writeValueAsString(with("username", "cus")));
            assertThat(bad).startsWith("400|application/json");
            assertThat(JSON.readTree(bad.substring(bad.indexOf('|', 4) + 1)).at("/error/code").asText())
                    .isEqualTo("VALIDATION_ERROR");
            i++;
        }
    }

    /** TC-33: log không chứa mật khẩu hay bản băm, cả khi thành công lẫn thất bại. */
    @Test
    void logsNeverContainPasswordsOrHashes() throws Exception {
        register(with("password", "Zq9!UniquePw", "confirmPassword", "Zq9!UniquePw")).andExpect(status().isCreated());
        register(with("password", "Zq9!UniquePw", "confirmPassword", "Zq9!OtherPw")).andExpect(status().isBadRequest());
        register(with("username", "cus", "password", "Zq9!UniquePw", "confirmPassword", "Zq9!UniquePw"))
                .andExpect(status().isBadRequest());
        String hash = jdbc.queryForObject("select password_hash from identity.users", String.class);
        String all = logs.entries().stream().map(e -> e.message() + " "
                + (e.thrown() == null ? "" : e.thrown().getMessage())).reduce("", String::concat);
        assertThat(all).doesNotContain("Zq9!UniquePw", "Zq9!OtherPw", hash);
    }

    /** TC-45: không có dòng ADMIN/STAFF nào do API tạo ra. */
    @Test
    void onlyCustomerRoleIsEverAssigned() throws Exception {
        for (int i = 0; i < 3; i++) {
            register(with("username", "role_user" + i, "email", "r" + i + "@example.com")).andExpect(status().isCreated());
        }
        assertThat(jdbc.queryForList("select distinct r.code from identity.user_roles ur join identity.roles r "
                + "on r.id = ur.role_id", String.class)).containsExactly("CUSTOMER");
    }

    // ---------- Phase 3 (ticket 0028): surrogate lẻ, khoảng trắng Unicode, ký tự tàng hình ----------

    /** Dựng JSON thô từ các cặp tên trường → nội dung đã escape (dùng để chèn {@code \\ud800} nguyên văn). */
    private static String rawJson(String... overrides) {
        Map<String, String> m = new LinkedHashMap<>();
        valid().forEach((k, v) -> m.put(k, String.valueOf(v)));
        for (int i = 0; i < overrides.length; i += 2) {
            m.put(overrides[i], overrides[i + 1]);
        }
        StringBuilder sb = new StringBuilder("{");
        m.forEach((k, v) -> sb.append('"').append(k).append("\":\"").append(v).append("\","));
        sb.setLength(sb.length() - 1);
        return sb.append('}').toString();
    }

    /** TC-61: surrogate lẻ ở fullName (JSON thô {@code \\ud800}/{@code \\udc00}) → 400 details.fullName, không tạo user, không lưu {@code ?}. */
    @ParameterizedTest
    @ValueSource(strings = {"A\\ud800B", "A\\udc00B", "A\\ud800", "\\udc00A", "A\\udc00\\ud800B"})
    void loneSurrogateInFullNameIsRejected(String escaped) throws Exception {
        ResultActions r = registerRaw(rawJson("fullName", escaped));
        assertError(r, 400, "VALIDATION_ERROR");
        r.andExpect(jsonPath("$.error.details.fullName").value(ErrorCode.FULL_NAME_INVALID.getMessage()));
        assertThat(count("users")).isZero();
        assertThat(count("user_security_events")).isZero();
    }

    /** TC-61: surrogate lẻ ở password (cả khi confirmPassword giống hệt) → 400 details.password; không băm, không tạo user. */
    @ParameterizedTest
    @ValueSource(strings = {"abcd\\ud800efghij", "abcd\\udc00efghij", "abcdefgh\\ud800", "\\udc00abcdefgh"})
    void loneSurrogateInPasswordIsRejected(String escaped) throws Exception {
        ResultActions r = registerRaw(rawJson("password", escaped, "confirmPassword", escaped));
        assertError(r, 400, "VALIDATION_ERROR");
        r.andExpect(jsonPath("$.error.details.password").value(ErrorCode.PASSWORD_INVALID.getMessage()));
        assertThat(count("users")).isZero();
    }

    /** TC-61: confirmPassword có surrogate lẻ, password hợp lệ → PASSWORD_MISMATCH (so sánh nguyên văn, không biến đổi). */
    @Test
    void loneSurrogateInConfirmPasswordIsAMismatch() throws Exception {
        ResultActions r = registerRaw(rawJson("password", "abcdefghij", "confirmPassword", "abcdefghi\\ud800"));
        assertError(r, 400, "PASSWORD_MISMATCH");
        assertThat(count("users")).isZero();
        // Mật khẩu hợp lệ chứa '?' không bị coi là khớp với surrogate lẻ (nếu bị đổi thành '?' sẽ khớp nhầm).
        assertError(registerRaw(rawJson("password", "abcdefghi?", "confirmPassword", "abcdefghi\\ud800")), 400,
                "PASSWORD_MISMATCH");
        assertThat(count("users")).isZero();
    }

    /** TC-61: cùng kiểm tra qua HTTP thật (Tomcat, không MockMvc) cho fullName và password. */
    @Test
    void loneSurrogateIsRejectedOverRealHttp() throws Exception {
        String a = rawPost("application/json", rawJson("fullName", "A\\ud800B"));
        assertThat(a).startsWith("400|").contains("VALIDATION_ERROR").contains(ErrorCode.FULL_NAME_INVALID.getMessage());
        String b = rawPost("application/json", rawJson("password", "abcd\\ud800efghij", "confirmPassword",
                "abcd\\ud800efghij"));
        assertThat(b).startsWith("400|").contains(ErrorCode.PASSWORD_INVALID.getMessage());
        assertThat(count("users")).isZero();
    }

    /** TC-61: cặp surrogate hợp lệ (emoji, dạng escape {@code \\ud83d\\ude00}) ở fullName và password: 201, lưu và băm đúng chuỗi gửi lên. */
    @Test
    void validSurrogatePairsAreStoredExactly() throws Exception {
        String pw = "pass\uD83D\uDE00word\uD83D\uDE00";
        registerRaw(rawJson("fullName", "A\\ud83d\\ude00B", "password", "pass\\ud83d\\ude00word\\ud83d\\ude00",
                "confirmPassword", "pass\\ud83d\\ude00word\\ud83d\\ude00")).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select full_name from identity.users", String.class)).isEqualTo("A😀B");
        assertThat(encoder.matches(pw, jdbc.queryForObject("select password_hash from identity.users", String.class)))
                .isTrue();
    }

    /** TC-62: fullName chỉ có khoảng trắng Unicode (NBSP, U+2007, U+202F, U+3000, khoảng trắng thường) → 400 details.fullName. */
    @ParameterizedTest
    @ValueSource(strings = {"\\u00a0", "\\u00a0\\u00a0", "\\u2007", "\\u202f", "\\u3000", "   ", "\\u2003\\u00a0 "})
    void unicodeBlankFullNameIsRejected(String escaped) throws Exception {
        ResultActions r = registerRaw(rawJson("fullName", escaped));
        assertError(r, 400, "VALIDATION_ERROR");
        r.andExpect(jsonPath("$.error.details.fullName").isNotEmpty());
        assertThat(count("users")).isZero();
    }

    /** TC-62: NBSP/U+3000 hai đầu quanh chữ → 201 và lưu đã cắt ("Nguyễn"); khoảng trắng giữa tên giữ nguyên. */
    @Test
    void unicodeSpacesAroundNameAreTrimmed() throws Exception {
        registerRaw(rawJson("fullName", "\\u00a0Nguyễn\\u3000")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fullName").value("Nguyễn"));
        assertThat(jdbc.queryForObject("select full_name from identity.users", String.class)).isEqualTo("Nguyễn");
        wipe();
        registerRaw(rawJson("fullName", "\\u00a0Nguyễn\\u00a0Văn A\\u202f")).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select full_name from identity.users", String.class))
                .isEqualTo("Nguyễn\u00a0Văn A");
    }

    /** TC-63: U+2028, U+2029 và ký tự định dạng tàng hình (U+200B, U+FEFF, U+202E...) giữa tên → 400 details.fullName. */
    @ParameterizedTest
    @ValueSource(strings = {"A\\u2028B", "A\\u2029B", "A\\u200bB", "A\\ufeffB", "A\\u202eB", "A\\u00adB", "A\\u2060B",
            "\\u200bA", "A\\u200b"})
    void invisibleFormatCharactersInFullNameAreRejected(String escaped) throws Exception {
        ResultActions r = registerRaw(rawJson("fullName", escaped));
        assertError(r, 400, "VALIDATION_ERROR");
        r.andExpect(jsonPath("$.error.details.fullName").isNotEmpty());
        assertThat(count("users")).isZero();
    }

    /** TC-63: ZWJ trong emoji ghép, ZWNJ giữa hai chữ, chữ có dấu và CJK vẫn 201 và lưu nguyên văn. */
    @ParameterizedTest
    @ValueSource(strings = {"\\ud83d\\udc69\\u200d\\ud83d\\udc69\\u200d\\ud83d\\udc67", "A\\u200cB", "Nguyễn Văn A", "李小龍"})
    void joinersAndLettersInFullNameAreAccepted(String escaped) throws Exception {
        registerRaw(rawJson("fullName", escaped)).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select full_name from identity.users", String.class))
                .isEqualTo(JSON.readValue("\"" + escaped + "\"", String.class));
    }

    /** Dùng UUID để tránh cảnh báo import không dùng khi mở rộng test. */
    @SuppressWarnings("unused")
    private static final Class<?> UNUSED = UUID.class;
}
