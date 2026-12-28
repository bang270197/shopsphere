package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.support.CaptchaTestSupport;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import com.shopsphere.support.TestClientMessageId;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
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
import java.util.concurrent.TimeUnit;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp thật cho {@code POST /api/v1/auth/login} (ticket 0031): ứng dụng đầy đủ + Postgres 16 thật
 * (Testcontainers) + HTTP thật ({@link RealHttp}, luôn gửi {@code X-Client-Message-Id} hợp lệ). Không transactional, dọn dữ
 * liệu sau mỗi test. Thời gian (khóa/mở khóa) dùng {@link MutableClock}, không {@code sleep}. Phủ TC-01..52 (trừ TC-35 ở
 * {@code JwtSecretStartupTest}, cờ {@code Secure} ở {@code LoginCookieSecureIntegrationTest}, TC-50/51 ở test đơn vị và ArchUnit).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(LoginApiIntegrationTest.TestClockConfig.class)
class LoginApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Thay đồng hồ ứng dụng bằng {@link MutableClock} để tua thời gian trong test. */
    @TestConfiguration
    static class TestClockConfig {

        /** Đồng hồ có thể tua, được ưu tiên hơn đồng hồ hệ thống của ứng dụng. */
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    private static final String URL = "/api/v1/auth/login";
    private static final String ORIGIN = "http://localhost:3000";
    private static final String PASSWORD = "StrongPass123";
    private static final String OTHER_PASSWORD = "WrongPass456";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder realEncoder;
    @Autowired RecordingCaptchaAnswerGenerator answers;
    @Autowired MutableClock clock;
    @Value("${app.jwt.secret}") String jwtSecret;
    @LocalServerPort int port;
    @MockitoSpyBean PasswordEncoder encoder;
    @MockitoSpyBean UserRepository userRepository;

    private LogCapture logs;

    /** Dọn dữ liệu, trả đồng hồ về giờ thật, bắt log và xóa lịch sử gọi của spy BCrypt. */
    @BeforeEach
    void setUp() {
        wipe();
        clock.useSystemTime();
        clearInvocations(encoder);
        logs = new LogCapture();
    }

    /** Gỡ bộ bắt log, khôi phục dữ liệu seed (vai trò/quyền test có thể sửa) và dọn dữ liệu. */
    @AfterEach
    void tearDown() {
        logs.close();
        clock.useSystemTime();
        jdbc.update("update identity.roles set deleted_at = null where code = 'CUSTOMER'");
        jdbc.update("update identity.permissions set deleted_at = null");
        jdbc.update("update identity.role_permissions set deleted_at = null");
        wipe();
    }

    /** Xóa token, sự kiện, gán vai trò và người dùng (theo thứ tự khóa ngoại). */
    private void wipe() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
    }

    // ---------- helpers ----------

    /** Tạo người dùng giả với mật khẩu {@code PASSWORD}, trạng thái và vai trò cho trước; trả id. */
    private UUID createUser(String username, String email, String status, String... roleCodes) {
        jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone, status, "
                + "password_changed_at) values (?, ?, ?, 'Nguyễn Văn A', '0912345678', ?, now())",
                username, email, realEncoder.encode(PASSWORD), status);
        UUID id = jdbc.queryForObject("select id from identity.users where username = ?", UUID.class, username);
        for (String role : roleCodes) {
            jdbc.update("insert into identity.user_roles (user_id, role_id) "
                    + "select ?, id from identity.roles where code = ? and deleted_at is null", id, role);
        }
        return id;
    }

    /** Người dùng CUSTOMER ACTIVE mặc định của hầu hết test. */
    private UUID customer() {
        return createUser("customer01", "customer01@example.com", "ACTIVE", "CUSTOMER");
    }

    /** Header mặc định của request đăng nhập. */
    private static Map<String, String> headers() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        h.put("User-Agent", "JUnit-Agent/1.0");
        return h;
    }

    /** Body JSON {@code {identifier, password, captchaId, captchaAnswer}} với một CAPTCHA mới (ticket 0035). */
    private String body(String identifier, String password) throws Exception {
        return CaptchaTestSupport.loginJson(port, answers, identifier, password);
    }

    /** Đăng nhập qua HTTP thật. */
    private Response login(String identifier, String password) throws Exception {
        return RealHttp.send(port, "POST", URL, headers(), body(identifier, password));
    }

    /** Gửi thân JSON thô tới endpoint đăng nhập. */
    private Response raw(String json) throws Exception {
        return RealHttp.send(port, "POST", URL, headers(), json);
    }

    /** Phân tích thân phản hồi thành cây JSON. */
    private static JsonNode json(Response response) throws Exception {
        return JSON.readTree(response.body());
    }

    /** Một dòng bảng users của tài khoản theo username. */
    private Map<String, Object> row(String username) {
        return jdbc.queryForMap("select status, failed_login_attempts, locked_until, last_login_at "
                + "from identity.users where username = ?", username);
    }

    /** Số lần sai hiện tại của tài khoản. */
    private int attempts(String username) {
        return (Integer) row(username).get("failed_login_attempts");
    }

    /** Loại các sự kiện của người dùng theo thứ tự thời gian. */
    private List<String> eventTypes(UUID userId) {
        return jdbc.queryForList("select event_type from identity.user_security_events where user_id = ? "
                + "order by created_at", String.class, userId);
    }

    /** Giá trị {@code metadata.reason} của các sự kiện {@code LOGIN_FAILED} của người dùng theo thứ tự thời gian. */
    private List<String> failedReasons(UUID userId) {
        return jdbc.queryForList("select metadata->>'reason' from identity.user_security_events "
                + "where user_id = ? and event_type = 'LOGIN_FAILED' order by created_at, id", String.class, userId);
    }

    /** Số dòng của bảng trong schema identity. */
    private int count(String table) {
        return jdbc.queryForObject("select count(*) from identity." + table, Integer.class);
    }

    /** Giá trị {@code Set-Cookie} đầu tiên (refresh token) hoặc null. */
    private static String cookie(Response r) {
        return r.headers().firstValue("Set-Cookie").orElse(null);
    }

    /** Giá trị của cookie {@code refresh_token} (phần trước dấu {@code ;}). */
    private static String refreshValue(Response r) {
        String c = cookie(r);
        assertThat(c).startsWith("refresh_token=");
        return c.substring("refresh_token=".length(), c.indexOf(';'));
    }

    /** Giải mã và kiểm chữ ký JWT bằng bộ giải mã độc lập với code của ứng dụng. */
    private Jwt decode(String token) {
        return NimbusJwtDecoder.withSecretKey(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build().decode(token);
    }

    /** Khóa tài khoản bằng 5 lần sai thật qua HTTP. */
    private void lockViaHttp(String identifier) throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(login(identifier, OTHER_PASSWORD).status()).isEqualTo(401);
        }
    }

    /** Khẳng định phản hồi lỗi: status, mã lỗi, không token, không cookie. */
    private static void assertError(Response r, int status, String code) throws Exception {
        assertThat(r.status()).isEqualTo(status);
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isFalse();
        assertThat(j.path("error").path("code").asText()).isEqualTo(code);
        assertThat(j.has("data")).isFalse();
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
        assertThat(r.body()).doesNotContain("accessToken").doesNotContain("lockedUntil");
    }

    // ---------- 400: dữ liệu đầu vào (TC-01..09, TC-17) ----------

    /** TC-01, TC-02: thiếu identifier hoặc password → 400 VALIDATION_ERROR kèm details đúng trường. */
    @Test
    void missingFieldsAre400WithDetails() throws Exception {
        customer();
        Response noIdentifier = raw("{\"password\":\"" + PASSWORD + "\"}");
        assertError(noIdentifier, 400, "VALIDATION_ERROR");
        assertThat(json(noIdentifier).path("error").path("details").has("identifier")).isTrue();

        Response noPassword = raw("{\"identifier\":\"customer01\"}");
        assertError(noPassword, 400, "VALIDATION_ERROR");
        assertThat(json(noPassword).path("error").path("details").has("password")).isTrue();
        assertThat(json(noPassword).path("error").path("details").has("identifier")).isFalse();
    }

    /** TC-03: identifier rỗng, chỉ khoảng trắng, chỉ khoảng trắng Unicode → 400, details.identifier. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", " 　 "})
    void blankIdentifierIs400(String identifier) throws Exception {
        Response r = login(identifier, PASSWORD);
        assertError(r, 400, "VALIDATION_ERROR");
        assertThat(json(r).path("error").path("details").path("identifier").asText())
                .isEqualTo("Tên đăng nhập hoặc email không được để trống và tối đa 255 ký tự");
    }

    /** TC-04: identifier 255 ký tự được xử lý (401 vì không tồn tại), 256 ký tự → 400. */
    @Test
    void identifierLengthLimit() throws Exception {
        assertError(login("a".repeat(256), PASSWORD), 400, "VALIDATION_ERROR");
        assertError(login("a".repeat(255), PASSWORD), 401, "INVALID_CREDENTIALS");
    }

    /** TC-05: 73 byte và 37 ký tự có dấu (74 byte) → 400 PASSWORD_TOO_LONG; 72 byte đi tiếp (401), không cắt âm thầm. */
    @Test
    void passwordOver72BytesIs400AndNeverTruncated() throws Exception {
        customer();
        Response tooLong = login("customer01", "a".repeat(73));
        assertError(tooLong, 400, "VALIDATION_ERROR");
        assertThat(json(tooLong).path("error").path("details").path("password").asText()).contains("72 byte");
        assertError(login("customer01", "é".repeat(37)), 400, "VALIDATION_ERROR");
        assertError(login("customer01", "é".repeat(36)), 401, "INVALID_CREDENTIALS");
        assertError(login("customer01", "a".repeat(72)), 401, "INVALID_CREDENTIALS");

        // Mật khẩu thật dài 72 byte, đăng nhập đúng 72 byte thì được; 73 byte (thêm 1) bị từ chối thay vì cắt về 72.
        String seventyTwo = "p".repeat(72);
        jdbc.update("update identity.users set password_hash = ? where username = 'customer01'",
                realEncoder.encode(seventyTwo));
        assertThat(login("customer01", seventyTwo).status()).isEqualTo(200);
        assertError(login("customer01", seventyTwo + "x"), 400, "VALIDATION_ERROR");
    }

    /** TC-06: mật khẩu chứa NUL hoặc surrogate lẻ → 400 (details.password là PASSWORD_INVALID). */
    @Test
    void passwordWithNulOrLoneSurrogateIs400() throws Exception {
        customer();
        Response nul = raw("{\"identifier\":\"customer01\",\"password\":\"Pass\\u0000word123\"}");
        assertError(nul, 400, "VALIDATION_ERROR");
        assertThat(json(nul).path("error").path("details").path("password").asText()).contains("NUL");
        Response lone = raw("{\"identifier\":\"customer01\",\"password\":\"Pass\\ud83dword123\"}");
        assertError(lone, 400, "VALIDATION_ERROR");
        assertThat(json(lone).path("error").path("details").has("password")).isTrue();
    }

    /** TC-07: JSON sai cú pháp, trường lạ ({@code role}), mật khẩu là số, khóa trùng, dữ liệu thừa → 400 VALIDATION_ERROR. */
    @Test
    void malformedAndUnknownJsonIs400() throws Exception {
        customer();
        for (String bad : new String[] {"{not json", "", "[]", "null",
                "{\"identifier\":\"customer01\",\"password\":\"StrongPass123\",\"role\":\"ADMIN\"}",
                "{\"identifier\":\"customer01\",\"password\":12345678}",
                "{\"identifier\":123,\"password\":\"StrongPass123\"}",
                "{\"identifier\":\"customer01\",\"identifier\":\"x\",\"password\":\"StrongPass123\"}",
                "{\"identifier\":\"customer01\",\"password\":\"StrongPass123\"} trailing"}) {
            assertError(raw(bad), 400, "VALIDATION_ERROR");
        }
        assertThat(count("user_security_events")).isZero();
    }

    /** TC-08: thiếu hoặc sai {@code X-Client-Message-Id} → 400 CLIENT_MESSAGE_ID_INVALID, chưa xử lý đăng nhập. */
    @Test
    void missingOrBadClientMessageIdIs400AndNothingProcessed() throws Exception {
        customer();
        Map<String, String> noHeader = headers();
        Response missing = RealHttp.sendExact(port, "POST", URL, noHeader, body("customer01", OTHER_PASSWORD));
        assertError(missing, 400, "CLIENT_MESSAGE_ID_INVALID");
        Map<String, String> bad = headers();
        bad.put("X-Client-Message-Id", "not-valid");
        assertError(RealHttp.sendExact(port, "POST", URL, bad, body("customer01", OTHER_PASSWORD)), 400,
                "CLIENT_MESSAGE_ID_INVALID");

        assertThat(attempts("customer01")).isZero();
        assertThat(count("user_security_events")).isZero();
        verify(encoder, never()).matches(anyString(), anyString());
    }

    /** TC-09, TC-17: mọi request 400 (kể cả mật khẩu 7 ký tự) không tăng bộ đếm, không sự kiện, không BCrypt. */
    @Test
    void validationFailuresNeverTouchCounterEventsOrBcrypt() throws Exception {
        customer();
        for (int i = 0; i < 3; i++) {
            assertError(login("customer01", "1234567"), 400, "VALIDATION_ERROR");
        }
        Response shortPw = login("customer01", "abc");
        assertThat(json(shortPw).path("error").path("details").path("password").asText())
                .isEqualTo("Mật khẩu phải có ít nhất 8 ký tự");
        assertError(login("", PASSWORD), 400, "VALIDATION_ERROR");
        assertError(raw("{bad"), 400, "VALIDATION_ERROR");

        assertThat(attempts("customer01")).isZero();
        assertThat(row("customer01").get("status")).isEqualTo("ACTIVE");
        assertThat(count("user_security_events")).isZero();
        assertThat(count("refresh_tokens")).isZero();
        verify(encoder, never()).matches(anyString(), anyString());
    }

    // ---------- xác thực (TC-10..18, TC-52) ----------

    /** TC-10: đăng nhập bằng username → 200, đúng cấu trúc hợp đồng, không có trường thừa. */
    @Test
    void loginWithUsernameSucceedsWithContractShape() throws Exception {
        UUID id = customer();

        Response r = login("customer01", PASSWORD);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Content-Type")).startsWith("application/json");
        JsonNode j = json(r);
        assertThat(j.path("success").asBoolean()).isTrue();
        assertThat(j.fieldNames()).toIterable().containsExactlyInAnyOrder("success", "data", "timestamp");
        JsonNode data = j.path("data");
        assertThat(data.fieldNames()).toIterable().containsExactlyInAnyOrder("accessToken", "tokenType", "expiresIn", "user");
        assertThat(data.path("accessToken").asText()).isNotBlank();
        assertThat(data.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(data.path("expiresIn").asInt()).isEqualTo(900);
        JsonNode user = data.path("user");
        assertThat(user.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "username", "email", "status", "roles");
        assertThat(user.path("id").asText()).isEqualTo(id.toString());
        assertThat(user.path("username").asText()).isEqualTo("customer01");
        assertThat(user.path("email").asText()).isEqualTo("customer01@example.com");
        assertThat(user.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(user.path("roles")).hasSize(1);
        assertThat(user.path("roles").get(0).asText()).isEqualTo("CUSTOMER");
        assertThat(j.path("timestamp").asText()).endsWith("Z");
        assertThat(r.header("Cache-Control")).contains("no-store");
        assertThat(r.header("X-Request-Id")).isNotBlank();
    }

    /** TC-11: đăng nhập bằng email → 200. */
    @Test
    void loginWithEmailSucceeds() throws Exception {
        customer();
        assertThat(login("customer01@example.com", PASSWORD).status()).isEqualTo(200);
    }

    /** TC-12: khác hoa/thường và có khoảng trắng hai đầu (kể cả NBSP) → 200, trả đúng chữ đã đăng ký. */
    @Test
    void identifierIsCaseInsensitiveAndTrimmed() throws Exception {
        createUser("Customer01", "Customer01@Example.com", "ACTIVE", "CUSTOMER");
        for (String id : new String[] {"CUSTOMER01", " customer01 ", " customer01@EXAMPLE.com　", "cUsToMeR01"}) {
            Response r = login(id, PASSWORD);
            assertThat(r.status()).as(id).isEqualTo(200);
            assertThat(json(r).path("data").path("user").path("username").asText()).isEqualTo("Customer01");
            assertThat(json(r).path("data").path("user").path("email").asText()).isEqualTo("Customer01@Example.com");
        }
    }

    /** TC-52: đăng ký xong đăng nhập được ngay bằng tài khoản vừa tạo (cả username và email). */
    @Test
    void registeredAccountCanLoginImmediately() throws Exception {
        String registerBody = JSON.writeValueAsString(Map.of("username", "newuser01", "email", "newuser01@example.com",
                "password", PASSWORD, "confirmPassword", PASSWORD, "fullName", "Trần Thị B", "phone", "0987654321"));
        assertThat(RealHttp.send(port, "POST", "/api/v1/auth/register", headers(), registerBody).status()).isEqualTo(201);

        Response byUsername = login("newuser01", PASSWORD);
        assertThat(byUsername.status()).isEqualTo(200);
        assertThat(json(byUsername).path("data").path("user").path("roles").get(0).asText()).isEqualTo("CUSTOMER");
        assertThat(login("NEWUSER01@example.com", PASSWORD).status()).isEqualTo(200);
    }

    /** TC-13: sai mật khẩu → 401 INVALID_CREDENTIALS, không token, không cookie, thông điệp tiếng Việt. */
    @Test
    void wrongPasswordIs401() throws Exception {
        customer();
        Response r = login("customer01", OTHER_PASSWORD);
        assertError(r, 401, "INVALID_CREDENTIALS");
        assertThat(json(r).path("error").path("message").asText()).isEqualTo("Tên đăng nhập, email hoặc mật khẩu không đúng");
    }

    /** TC-14: tài khoản không tồn tại (username và email) → thân và header y hệt TC-13 (trừ timestamp/requestId). */
    @Test
    void unknownAccountIsIndistinguishableFromWrongPassword() throws Exception {
        customer();
        Response wrong = login("customer01", OTHER_PASSWORD);
        for (String ghost : new String[] {"ghost01", "ghost01@example.com"}) {
            Response unknown = login(ghost, OTHER_PASSWORD);
            assertThat(unknown.status()).isEqualTo(wrong.status());
            assertThat(json(unknown).path("error")).isEqualTo(json(wrong).path("error"));
            assertThat(json(unknown).fieldNames()).toIterable().containsExactlyInAnyOrder("success", "error", "timestamp");
            assertThat(unknown.header("Content-Type")).isEqualTo(wrong.header("Content-Type"));
            assertThat(unknown.header("Cache-Control")).isEqualTo(wrong.header("Cache-Control"));
            assertThat(unknown.headers().map().keySet()).containsExactlyInAnyOrderElementsOf(wrong.headers().map().keySet());
        }
        assertThat(count("user_security_events")).as("TC-37: tài khoản lạ không ghi dòng nào").isEqualTo(1);
    }

    /** TC-15: tài khoản đã xóa mềm (đúng mật khẩu) → 401 giống TC-13, không có token. */
    @Test
    void softDeletedAccountIs401() throws Exception {
        createUser("gone01", "gone01@example.com", "ACTIVE", "CUSTOMER");
        jdbc.update("update identity.users set deleted_at = now() where username = 'gone01'");

        assertError(login("gone01", PASSWORD), 401, "INVALID_CREDENTIALS");
        assertError(login("gone01@example.com", PASSWORD), 401, "INVALID_CREDENTIALS");
        assertThat(count("refresh_tokens")).isZero();
        assertThat(count("user_security_events")).isZero();
    }

    /** TC-16, TC-27: DISABLED → 401 với đúng và sai mật khẩu; không bao giờ tự mở, kể cả sau 15 phút và có hạn khóa cũ. */
    @Test
    void disabledAccountIs401AndNeverUnlocks() throws Exception {
        UUID id = createUser("off01", "off01@example.com", "DISABLED", "CUSTOMER");
        jdbc.update("update identity.users set locked_until = now() - interval '1 hour', failed_login_attempts = 5 "
                + "where username = 'off01'");

        assertError(login("off01", PASSWORD), 401, "INVALID_CREDENTIALS");
        assertError(login("off01", OTHER_PASSWORD), 401, "INVALID_CREDENTIALS");
        clock.advance(Duration.ofHours(2));
        assertError(login("off01", PASSWORD), 401, "INVALID_CREDENTIALS");

        assertThat(row("off01").get("status")).isEqualTo("DISABLED");
        assertThat(attempts("off01")).isEqualTo(5);
        assertThat(eventTypes(id)).containsOnly("LOGIN_FAILED").hasSize(3);
        assertThat(count("refresh_tokens")).isZero();
        assertThat(jdbc.queryForList("select distinct metadata->>'reason' from identity.user_security_events",
                String.class)).containsExactly("DISABLED");
    }

    /** TC-18: user không tồn tại vẫn chạy BCrypt giả (đúng một lần) và số liệu thời gian tương đối được ghi lại. */
    @Test
    void unknownUserStillRunsOneBcryptAndTimingIsSimilar() throws Exception {
        customer();
        clearInvocations(encoder);
        assertThat(login("ghost01", PASSWORD).status()).isEqualTo(401);
        verify(encoder, times(1)).matches(anyString(), anyString());

        List<Long> known = new ArrayList<>();
        List<Long> unknown = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            long t0 = System.nanoTime();
            login("customer01", "Wrong" + i + "Pass123");
            known.add(System.nanoTime() - t0);
            long t1 = System.nanoTime();
            login("ghost01", "Wrong" + i + "Pass123");
            unknown.add(System.nanoTime() - t1);
            jdbc.update("update identity.users set failed_login_attempts = 0, status = 'ACTIVE', locked_until = null");
        }
        known.sort(Long::compare);
        unknown.sort(Long::compare);
        double medianKnown = known.get(6) / 1e6;
        double medianUnknown = unknown.get(6) / 1e6;
        System.out.printf("TC-18 median (ms): user tồn tại sai mật khẩu = %.2f, user không tồn tại = %.2f%n", medianKnown,
                medianUnknown);
        // Ở strength 4 của profile test, BCrypt chỉ ~1ms nên chênh lệch chủ yếu do ghi DB; chỉ chặn trường hợp lệch quá lớn.
        assertThat(Math.abs(medianKnown - medianUnknown)).isLessThan(150.0);
    }

    // ---------- khóa tài khoản (TC-19..27) ----------

    /** TC-19, TC-20, TC-43: sai lần 1-4 → 401 và bộ đếm 1..4; lần 5 → 401, LOCKED, +15 phút, LOGIN_FAILED + ACCOUNT_LOCKED đã commit. */
    @Test
    void fiveFailuresLockTheAccountForFifteenMinutes() throws Exception {
        UUID id = customer();
        for (int i = 1; i <= 4; i++) {
            assertError(login("customer01", OTHER_PASSWORD), 401, "INVALID_CREDENTIALS");
            assertThat(attempts("customer01")).isEqualTo(i);
            assertThat(row("customer01").get("status")).isEqualTo("ACTIVE");
            assertThat(row("customer01").get("locked_until")).isNull();
        }
        Instant before = Instant.now();

        assertError(login("customer01", OTHER_PASSWORD), 401, "INVALID_CREDENTIALS");

        Map<String, Object> row = row("customer01");
        assertThat(row.get("status")).isEqualTo("LOCKED");
        assertThat(attempts("customer01")).isEqualTo(5);
        Instant lockedUntil = ((Timestamp) row.get("locked_until")).toInstant();
        assertThat(Duration.between(before, lockedUntil)).isBetween(Duration.ofMinutes(14), Duration.ofMinutes(16));
        assertThat(eventTypes(id)).containsExactly("LOGIN_FAILED", "LOGIN_FAILED", "LOGIN_FAILED", "LOGIN_FAILED",
                "LOGIN_FAILED", "ACCOUNT_LOCKED");
        assertThat(count("refresh_tokens")).isZero();
    }

    /** TC-21: đang khóa + đúng mật khẩu → 423 ACCOUNT_TEMPORARILY_LOCKED, không lockedUntil, không token; sự kiện vẫn được ghi. */
    @Test
    void lockedAccountWithCorrectPasswordIs423() throws Exception {
        UUID id = customer();
        lockViaHttp("customer01");

        Response r = login("customer01", PASSWORD);

        assertError(r, 423, "ACCOUNT_TEMPORARILY_LOCKED");
        assertThat(json(r).path("error").path("message").asText()).isEqualTo("Tài khoản của bạn đang bị khóa tạm thời, vui lòng thử lại sau");
        assertThat(r.body()).doesNotContainIgnoringCase("until");
        assertThat(json(r).path("error").toString()).doesNotContain("15");
        assertThat(eventTypes(id)).hasSize(7);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where "
                + "metadata->>'reason' = 'LOCKED'", Integer.class)).isEqualTo(1);
        // TC-54: 5 lần sai lúc chưa khóa (BAD_PASSWORD) + 1 lần đúng mật khẩu lúc đang khóa (LOCKED) là sự kiện cuối.
        assertThat(failedReasons(id)).containsExactly(
                "BAD_PASSWORD", "BAD_PASSWORD", "BAD_PASSWORD", "BAD_PASSWORD", "BAD_PASSWORD", "LOCKED");
    }

    /** TC-22: đang khóa + sai mật khẩu → 401; bộ đếm và locked_until không đổi (không kéo dài khóa); có LOGIN_FAILED. */
    @Test
    void lockedAccountWithWrongPasswordIs401WithoutExtendingLock() throws Exception {
        UUID id = customer();
        lockViaHttp("customer01");
        Object lockedUntil = row("customer01").get("locked_until");

        for (int i = 0; i < 3; i++) {
            assertError(login("customer01", OTHER_PASSWORD), 401, "INVALID_CREDENTIALS");
        }

        assertThat(attempts("customer01")).isEqualTo(5);
        assertThat(row("customer01").get("locked_until")).isEqualTo(lockedUntil);
        assertThat(eventTypes(id).stream().filter("LOGIN_FAILED"::equals).count()).isEqualTo(8);
        assertThat(eventTypes(id).stream().filter("ACCOUNT_LOCKED"::equals).count()).isEqualTo(1);
        // TC-54: sai mật khẩu khi đang khóa vẫn ghi lý do BAD_PASSWORD, không bao giờ LOCKED (lý do dành cho đúng mật khẩu).
        assertThat(failedReasons(id)).hasSize(8).containsOnly("BAD_PASSWORD");
    }

    /** TC-23: hết 15 phút + đúng mật khẩu → 200; ACCOUNT_UNLOCKED một lần rồi LOGIN_SUCCESS; bộ đếm 0; locked_until rỗng. */
    @Test
    void afterLockExpiresCorrectPasswordUnlocksAndLogsIn() throws Exception {
        UUID id = customer();
        lockViaHttp("customer01");
        clock.set(((Timestamp) row("customer01").get("locked_until")).toInstant().plusSeconds(1));

        Response r = login("customer01", PASSWORD);

        assertThat(r.status()).isEqualTo(200);
        Map<String, Object> row = row("customer01");
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(attempts("customer01")).isZero();
        assertThat(row.get("locked_until")).isNull();
        List<String> events = eventTypes(id);
        assertThat(events.stream().filter("ACCOUNT_UNLOCKED"::equals).count()).isEqualTo(1);
        assertThat(events.subList(events.size() - 2, events.size())).containsExactly("ACCOUNT_UNLOCKED", "LOGIN_SUCCESS");
        assertThat(row.get("last_login_at")).isNotNull();
    }

    /** TC-24: hết 15 phút + sai mật khẩu → 401; ACCOUNT_UNLOCKED; bộ đếm bắt đầu lại từ 1; trạng thái ACTIVE. */
    @Test
    void afterLockExpiresWrongPasswordRestartsCounterAtOne() throws Exception {
        UUID id = customer();
        lockViaHttp("customer01");
        clock.set(((Timestamp) row("customer01").get("locked_until")).toInstant().plusSeconds(1));

        assertError(login("customer01", OTHER_PASSWORD), 401, "INVALID_CREDENTIALS");

        assertThat(row("customer01").get("status")).isEqualTo("ACTIVE");
        assertThat(attempts("customer01")).isEqualTo(1);
        assertThat(row("customer01").get("locked_until")).isNull();
        assertThat(eventTypes(id).stream().filter("ACCOUNT_UNLOCKED"::equals).count()).isEqualTo(1);
    }

    /** TC-25: thành công sau 4 lần sai → bộ đếm về 0. */
    @Test
    void successAfterFourFailuresResetsCounter() throws Exception {
        customer();
        for (int i = 0; i < 4; i++) {
            login("customer01", OTHER_PASSWORD);
        }
        assertThat(attempts("customer01")).isEqualTo(4);

        assertThat(login("customer01", PASSWORD).status()).isEqualTo(200);

        assertThat(attempts("customer01")).isZero();
    }

    /** TC-26: đúng tại {@code locked_until} coi là hết khóa; trước 1 mili-giây thì vẫn 423. */
    @Test
    void boundaryAtLockedUntilIsInclusive() throws Exception {
        customer();
        lockViaHttp("customer01");
        Instant lockedUntil = ((Timestamp) row("customer01").get("locked_until")).toInstant();

        clock.set(lockedUntil.minusMillis(1));
        assertError(login("customer01", PASSWORD), 423, "ACCOUNT_TEMPORARILY_LOCKED");
        clock.set(lockedUntil);
        assertThat(login("customer01", PASSWORD).status()).isEqualTo(200);
    }

    /** Khóa tay của ADMIN (LOCKED, không có hạn) → 401 chung kể cả đúng mật khẩu, không bao giờ tự mở. */
    @Test
    void manuallyLockedAccountStaysLocked() throws Exception {
        createUser("held01", "held01@example.com", "LOCKED", "CUSTOMER");
        clock.advance(Duration.ofDays(30));
        assertError(login("held01", PASSWORD), 401, "INVALID_CREDENTIALS");
        assertThat(row("held01").get("status")).isEqualTo("LOCKED");
    }

    // ---------- token và cookie (TC-28..34) ----------

    /** TC-28: JWT HS256 hợp lệ; iss, aud, sub = userId, jti duy nhất; exp - iat = 900; chỉ các claim của hợp đồng. */
    @Test
    void accessTokenIsAValidHs256Jwt() throws Exception {
        UUID id = customer();
        Jwt first = decode(json(login("customer01", PASSWORD)).path("data").path("accessToken").asText());
        Jwt second = decode(json(login("customer01", PASSWORD)).path("data").path("accessToken").asText());

        assertThat(first.getHeaders()).containsEntry("alg", "HS256").containsEntry("typ", "JWT");
        assertThat(first.getSubject()).isEqualTo(id.toString());
        assertThat(first.getClaimAsString("iss")).isEqualTo("shopsphere");
        assertThat(first.getAudience()).containsExactly("shopsphere-api");
        assertThat(first.getExpiresAt().getEpochSecond() - first.getIssuedAt().getEpochSecond()).isEqualTo(900);
        assertThat(first.getId()).isNotBlank().isNotEqualTo(second.getId());
        assertThat(first.getClaims().keySet()).containsExactlyInAnyOrder("sub", "iss", "aud", "iat", "exp", "jti", "roles",
                "perms");
    }

    /** TC-29: roles và perms đúng theo DB (CUSTOMER → 3 quyền); quyền xóa mềm không có mặt; vai trò xóa mềm không có mặt. */
    @Test
    void rolesAndPermsComeFromTheDatabase() throws Exception {
        customer();
        Jwt jwt = decode(json(login("customer01", PASSWORD)).path("data").path("accessToken").asText());
        assertThat(jwt.<List<String>>getClaim("roles")).containsExactly("CUSTOMER");
        assertThat(jwt.<List<String>>getClaim("perms")).containsExactly("order:create", "order:read_own", "product:read");

        jdbc.update("update identity.permissions set deleted_at = now() where code = 'order:create'");
        Jwt withoutPermission = decode(json(login("customer01", PASSWORD)).path("data").path("accessToken").asText());
        assertThat(withoutPermission.<List<String>>getClaim("perms")).containsExactly("order:read_own", "product:read");

        jdbc.update("update identity.roles set deleted_at = now() where code = 'CUSTOMER'");
        Response noRole = login("customer01", PASSWORD);
        assertThat(noRole.status()).isEqualTo(200);
        assertThat(json(noRole).path("data").path("user").path("roles")).isEmpty();
        Jwt empty = decode(json(noRole).path("data").path("accessToken").asText());
        assertThat(empty.<List<String>>getClaim("roles")).isEmpty();
        assertThat(empty.<List<String>>getClaim("perms")).isEmpty();
    }

    /** Người dùng nhiều vai trò: roles sắp xếp theo mã, perms là hợp không trùng. */
    @Test
    void multipleRolesUnionPermissions() throws Exception {
        createUser("both01", "both01@example.com", "ACTIVE", "STAFF", "CUSTOMER");
        Jwt jwt = decode(json(login("both01", PASSWORD)).path("data").path("accessToken").asText());
        assertThat(jwt.<List<String>>getClaim("roles")).containsExactly("CUSTOMER", "STAFF");
        assertThat(jwt.<List<String>>getClaim("perms")).containsExactlyInAnyOrder("product:read", "order:create",
                "order:read_own", "order:read", "order:update");
    }

    /** TC-30: cookie refresh_token có HttpOnly, Path=/api/v1/auth, SameSite=Lax, Max-Age=604800; chưa Secure ở cấu hình test. */
    @Test
    void refreshCookieHasRequiredAttributes() throws Exception {
        customer();
        Response r = login("customer01", PASSWORD);

        List<String> cookies = r.headers().allValues("Set-Cookie");
        assertThat(cookies).hasSize(1);
        String c = cookies.get(0);
        assertThat(c).startsWith("refresh_token=").contains("; HttpOnly").contains("; Path=/api/v1/auth")
                .contains("; SameSite=Lax").contains("; Max-Age=604800").doesNotContain("Secure").doesNotContain("Domain");
    }

    /** TC-31: JSON không chứa refresh token, hash, bộ đếm, lockedUntil, deleted_at hay dữ liệu cá nhân khác. */
    @Test
    void jsonNeverExposesRefreshTokenOrInternals() throws Exception {
        customer();
        Response r = login("customer01", PASSWORD);
        String refresh = refreshValue(r);
        String hash = jdbc.queryForObject("select token_hash from identity.refresh_tokens", String.class);
        String passwordHash = jdbc.queryForObject("select password_hash from identity.users", String.class);

        assertThat(r.body()).doesNotContain(refresh).doesNotContain(hash).doesNotContain(passwordHash)
                .doesNotContainIgnoringCase("refresh").doesNotContain("failed").doesNotContain("locked")
                .doesNotContain("deleted").doesNotContain("password").doesNotContain("0912345678")
                .doesNotContain("Nguyễn Văn A").doesNotContain("fullName").doesNotContain("phone");
    }

    /** TC-32: refresh_tokens có đúng 1 dòng mới: hash 64 ký tự khác cookie, family mới, hạn ≈ +7 ngày, chưa thu hồi. */
    @Test
    void successInsertsExactlyOneHashedRefreshTokenRow() throws Exception {
        UUID id = customer();
        Instant before = Instant.now();
        Response r = login("customer01", PASSWORD);
        String raw = refreshValue(r);

        Map<String, Object> row = jdbc.queryForMap("select * from identity.refresh_tokens");
        assertThat(count("refresh_tokens")).isEqualTo(1);
        assertThat(row.get("user_id")).isEqualTo(id);
        assertThat((String) row.get("token_hash")).hasSize(64).matches("[0-9a-f]{64}").isNotEqualTo(raw);
        assertThat(raw).hasSize(43);
        assertThat(row.get("family_id")).isNotNull();
        Instant expires = ((Timestamp) row.get("expires_at")).toInstant();
        assertThat(Duration.between(before, expires)).isBetween(Duration.ofDays(7).minusMinutes(1), Duration.ofDays(7).plusMinutes(1));
        assertThat(row.get("revoked_at")).isNull();
        assertThat(row.get("replaced_by")).isNull();
        assertThat(row.get("ip_address")).isEqualTo("127.0.0.1");
        assertThat(row.get("user_agent")).isEqualTo("JUnit-Agent/1.0");
        String expectedHash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(raw.getBytes(StandardCharsets.UTF_8)));
        assertThat(row.get("token_hash")).isEqualTo(expectedHash);
    }

    /** TC-33: mọi loại thất bại không tạo refresh_tokens và không có Set-Cookie. */
    @Test
    void failuresNeverCreateRefreshTokensOrCookies() throws Exception {
        customer();
        createUser("off01", "off01@example.com", "DISABLED", "CUSTOMER");
        List<Response> failures = new ArrayList<>();
        failures.add(login("customer01", OTHER_PASSWORD));
        failures.add(login("ghost01", PASSWORD));
        failures.add(login("off01", PASSWORD));
        failures.add(login("customer01", "short"));
        failures.add(raw("{bad"));
        lockViaHttp("customer01");
        failures.add(login("customer01", PASSWORD)); // 423

        for (Response f : failures) {
            assertThat(f.headers().allValues("Set-Cookie")).isEmpty();
            assertThat(f.body()).doesNotContain("accessToken");
        }
        assertThat(count("refresh_tokens")).isZero();
    }

    /** TC-34: hai lần đăng nhập thành công → hai family khác nhau và hai token khác nhau. */
    @Test
    void eachLoginOpensANewFamily() throws Exception {
        customer();
        String a = refreshValue(login("customer01", PASSWORD));
        String b = refreshValue(login("customer01", PASSWORD));

        assertThat(a).isNotEqualTo(b);
        assertThat(jdbc.queryForObject("select count(distinct family_id) from identity.refresh_tokens", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(distinct token_hash) from identity.refresh_tokens", Integer.class))
                .isEqualTo(2);
    }

    // ---------- audit, log, đồng thời (TC-36..43) ----------

    /** TC-36: thành công → một LOGIN_SUCCESS có IP, user-agent, clientMessageId trong metadata; last_login_at cập nhật. */
    @Test
    void successRecordsOneEventWithClientInfo() throws Exception {
        UUID id = customer();
        String clientMessageId = TestClientMessageId.next("auditor");
        Map<String, String> h = headers();
        h.put("X-Client-Message-Id", clientMessageId);

        assertThat(RealHttp.send(port, "POST", URL, h, body("customer01", PASSWORD)).status()).isEqualTo(200);

        Map<String, Object> event = jdbc.queryForMap("select * from identity.user_security_events");
        assertThat(count("user_security_events")).isEqualTo(1);
        assertThat(event.get("event_type")).isEqualTo("LOGIN_SUCCESS");
        assertThat(event.get("result")).isEqualTo("SUCCESS");
        assertThat(event.get("user_id")).isEqualTo(id);
        assertThat(event.get("ip_address")).isEqualTo("127.0.0.1");
        assertThat(event.get("user_agent")).isEqualTo("JUnit-Agent/1.0");
        assertThat(event.get("metadata").toString()).contains(clientMessageId);
        assertThat(row("customer01").get("last_login_at")).isNotNull();
    }

    /** TC-37: sai mật khẩu → một LOGIN_FAILED với reason BAD_PASSWORD; identifier lạ → không dòng nào, kể cả trong metadata. */
    @Test
    void failureRecordsOneEventAndUnknownIdentifiersLeaveNoTrace() throws Exception {
        UUID id = customer();
        login("customer01", OTHER_PASSWORD);
        login("ghost-user", PASSWORD);
        login("ghost@example.com", PASSWORD);

        assertThat(count("user_security_events")).isEqualTo(1);
        Map<String, Object> event = jdbc.queryForMap("select * from identity.user_security_events");
        assertThat(event.get("event_type")).isEqualTo("LOGIN_FAILED");
        assertThat(event.get("result")).isEqualTo("FAILURE");
        assertThat(event.get("user_id")).isEqualTo(id);
        assertThat(jdbc.queryForObject("select metadata->>'reason' from identity.user_security_events", String.class))
                .isEqualTo("BAD_PASSWORD");
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events where metadata::text "
                + "like '%ghost%' or description like '%ghost%'", Integer.class)).isZero();
    }

    /** TC-38: quét toàn bộ log của một loạt request: không mật khẩu, hash, token, cookie, email, identifier, "Detail: Key". */
    @Test
    void logsNeverContainSecretsOrIdentifiers() throws Exception {
        createUser("customer01", "customer01@example.com", "ACTIVE", "CUSTOMER");
        createUser("off01", "off01@example.com", "DISABLED", "CUSTOMER");
        String passwordHash = jdbc.queryForObject("select password_hash from identity.users where username = 'customer01'",
                String.class);
        Response ok = login("customer01@example.com", PASSWORD);
        String access = json(ok).path("data").path("accessToken").asText();
        String refresh = refreshValue(ok);
        String refreshHash = jdbc.queryForObject("select token_hash from identity.refresh_tokens", String.class);
        login("customer01", OTHER_PASSWORD);
        login("ghost.user", "GhostPass123");
        login("ghost.user@example.com", "GhostPass123");
        login("off01", PASSWORD);
        login("customer01", "short");
        raw("{bad json customer01");
        lockViaHttp("customer01");
        login("customer01", PASSWORD);

        String all = logs.allText();
        assertThat(logs.entries()).isNotEmpty();
        assertThat(all).doesNotContain(PASSWORD).doesNotContain(OTHER_PASSWORD).doesNotContain("GhostPass123")
                .doesNotContain(passwordHash).doesNotContain(access).doesNotContain(refresh).doesNotContain(refreshHash)
                .doesNotContain("customer01").doesNotContain("ghost").doesNotContain("off01")
                .doesNotContain("@example.com").doesNotContain("Detail: Key").doesNotContain("Set-Cookie")
                .doesNotContain("refresh_token").doesNotContain("Bearer");
        for (String ident : new String[] {"customer01", "ghost.user", "off01"}) {
            assertThat(all).doesNotContain(sha256(ident));
        }
    }

    /** SHA-256 hex của chuỗi (để chứng minh log không chứa cả bản băm của identifier). */
    private static String sha256(String value) throws Exception {
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * TC-39: mọi dòng log trong request có requestId và clientMessageId; sau xác thực thành công có userId MDC; request
     * sau (thất bại) không còn userId (MDC được dọn).
     */
    @Test
    void logLinesCarryCorrelationAndUserIdOnlyAfterSuccess() throws Exception {
        UUID id = customer();
        // Mỗi request được thu thập riêng để tách rõ log của từng request.
        try (LogCapture success = new LogCapture()) {
            assertThat(login("customer01", PASSWORD).status()).isEqualTo(200);
            List<LogCapture.Entry> lines = success.from("com.shopsphere").stream()
                    .filter(e -> e.context().containsKey("requestId")).toList();
            assertThat(lines).isNotEmpty();
            assertThat(lines).allSatisfy(e -> {
                assertThat(e.context()).containsKeys("requestId", "clientMessageId");
                assertThat(e.context().get("clientMessageId")).matches("[A-Za-z0-9_.]{1,50}-[0-9]{17}");
            });
            assertThat(lines.stream().filter(e -> id.toString().equals(e.context().get("userId"))).count())
                    .as("có dòng sau xác thực mang userId").isGreaterThanOrEqualTo(1);
            assertThat(lines.stream().filter(e -> e.message().contains("Đăng nhập thành công")).findFirst())
                    .hasValueSatisfying(e -> assertThat(e.context()).containsEntry("userId", id.toString()));
        }
        try (LogCapture failure = new LogCapture()) {
            assertThat(login("customer01", OTHER_PASSWORD).status()).isEqualTo(401);
            assertThat(failure.from("com.shopsphere")).allSatisfy(e -> assertThat(e.context()).doesNotContainKey("userId"));
        }
    }

    /** TC-40: 20 request sai đồng thời cùng một user (HTTP thật) → bộ đếm = 5, khóa đúng một lần, đủ 20 LOGIN_FAILED, không deadlock. */
    @Test
    void twentyConcurrentWrongPasswordsLockExactlyOnce() throws Exception {
        UUID id = customer();
        List<Response> responses = concurrently(20, () -> login("customer01", OTHER_PASSWORD));

        assertThat(responses).allSatisfy(r -> assertThat(r.status()).isEqualTo(401));
        assertThat(attempts("customer01")).isEqualTo(5);
        assertThat(row("customer01").get("status")).isEqualTo("LOCKED");
        List<String> events = eventTypes(id);
        assertThat(events.stream().filter("ACCOUNT_LOCKED"::equals).count()).isEqualTo(1);
        assertThat(events.stream().filter("LOGIN_FAILED"::equals).count()).isEqualTo(20);
        assertThat(count("refresh_tokens")).isZero();
    }

    /** TC-40 (biến thể): 4 lần sai đồng thời không mất lượt nào: bộ đếm đúng 4, chưa khóa. */
    @Test
    void fourConcurrentWrongPasswordsLoseNoCount() throws Exception {
        customer();
        concurrently(4, () -> login("customer01", OTHER_PASSWORD));

        assertThat(attempts("customer01")).isEqualTo(4);
        assertThat(row("customer01").get("status")).isEqualTo("ACTIVE");
    }

    /** TC-41: nhiều request đồng thời đúng lúc hết khóa → đúng một ACCOUNT_UNLOCKED, tất cả đăng nhập đúng đều 200, bộ đếm 0. */
    @Test
    void concurrentRequestsAtExpiryUnlockExactlyOnce() throws Exception {
        UUID id = customer();
        lockViaHttp("customer01");
        clock.set(((Timestamp) row("customer01").get("locked_until")).toInstant().plusSeconds(1));

        List<Response> responses = concurrently(10, () -> login("customer01", PASSWORD));

        assertThat(responses).allSatisfy(r -> assertThat(r.status()).isEqualTo(200));
        List<String> events = eventTypes(id);
        assertThat(events.stream().filter("ACCOUNT_UNLOCKED"::equals).count()).isEqualTo(1);
        assertThat(events.stream().filter("LOGIN_SUCCESS"::equals).count()).isEqualTo(10);
        assertThat(attempts("customer01")).isZero();
        assertThat(row("customer01").get("status")).isEqualTo("ACTIVE");
        assertThat(row("customer01").get("locked_until")).isNull();
    }

    /** TC-42: nhiều đăng nhập thành công đồng thời cùng user → tất cả 200, mỗi lần một dòng refresh_tokens (family khác nhau). */
    @Test
    void concurrentSuccessfulLoginsEachGetOwnRefreshToken() throws Exception {
        customer();
        List<Response> responses = concurrently(8, () -> login("customer01", PASSWORD));

        assertThat(responses).allSatisfy(r -> assertThat(r.status()).isEqualTo(200));
        assertThat(count("refresh_tokens")).isEqualTo(8);
        assertThat(jdbc.queryForObject("select count(distinct family_id) from identity.refresh_tokens", Integer.class))
                .isEqualTo(8);
        assertThat(attempts("customer01")).isZero();
    }

    /** Chạy {@code n} lần {@code task} đồng thời (cùng xuất phát) và gom kết quả. */
    private List<Response> concurrently(int n, Callable<Response> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        try {
            CountDownLatch ready = new CountDownLatch(n);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Response>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return task.call();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Response> results = new ArrayList<>();
            for (Future<Response> f : futures) {
                results.add(f.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------- cấu hình và an toàn chung (TC-44..49) ----------

    /** TC-44: chỉ POST /api/v1/auth/login mở; GET, đường dẫn khác và phiên bản chưa mở vẫn 401 dạng bao. */
    @Test
    void onlyPostLoginIsOpen() throws Exception {
        for (String[] probe : new String[][] {{"GET", URL}, {"PUT", URL}, {"DELETE", URL}, {"POST", "/api/v1/auth/refresh"},
                {"POST", "/api/v1/auth/login/"}, {"POST", "/api/v1/auth/loginx"},
                {"POST", "/api/v2/auth/login"}, {"GET", "/api/v1/auth/register"}}) {
            Response r = RealHttp.send(port, probe[0], probe[1], headers(), "POST".equals(probe[0]) ? "{}" : null);
            assertThat(r.status()).as(probe[0] + " " + probe[1]).isEqualTo(401);
            assertThat(json(r).path("error").path("code").asText()).isEqualTo("UNAUTHORIZED");
        }
        // Đăng xuất (ticket 0032) không còn "denyAll" mà cần access token Bearer: thiếu token là MISSING_ACCESS_TOKEN.
        Response logout = RealHttp.send(port, "POST", "/api/v1/auth/logout", headers(), "{}");
        assertThat(logout.status()).isEqualTo(401);
        assertThat(json(logout).path("error").path("code").asText()).isEqualTo("MISSING_ACCESS_TOKEN");
    }

    /** TC-45: origin được phép nhận Allow-Credentials và đúng origin (không *) trên 200, 400, 401, 423; origin lạ không có header CORS. */
    @Test
    void corsAllowsCredentialsForConfiguredOriginOnly() throws Exception {
        customer();
        Map<String, String> h = headers();
        h.put("Origin", ORIGIN);

        Response ok = RealHttp.send(port, "POST", URL, h, body("customer01", PASSWORD));
        Response unauthorized = RealHttp.send(port, "POST", URL, h, body("customer01", OTHER_PASSWORD));
        Response invalid = RealHttp.send(port, "POST", URL, h, "{bad");
        Response noMessageId = RealHttp.sendExact(port, "POST", URL, h, body("customer01", PASSWORD));
        lockViaHttp("customer01");
        Response locked = RealHttp.send(port, "POST", URL, h, body("customer01", PASSWORD));

        assertThat(List.of(ok.status(), unauthorized.status(), invalid.status(), noMessageId.status(), locked.status()))
                .containsExactly(200, 401, 400, 400, 423);
        for (Response r : List.of(ok, unauthorized, invalid, noMessageId, locked)) {
            assertThat(r.header("Access-Control-Allow-Origin")).isEqualTo(ORIGIN);
            assertThat(r.header("Access-Control-Allow-Credentials")).isEqualTo("true");
            assertThat(r.header("Access-Control-Expose-Headers")).contains("X-Request-Id");
        }

        Map<String, String> foreign = headers();
        foreign.put("Origin", "https://evil.example");
        Response blocked = RealHttp.send(port, "POST", URL, foreign, body("customer01", PASSWORD));
        assertThat(blocked.header("Access-Control-Allow-Origin")).isNull();
        assertThat(blocked.header("Access-Control-Allow-Credentials")).isNull();

        Map<String, String> preflight = new LinkedHashMap<>();
        preflight.put("Origin", ORIGIN);
        preflight.put("Access-Control-Request-Method", "POST");
        preflight.put("Access-Control-Request-Headers", "content-type,x-client-message-id");
        Response pre = RealHttp.send(port, "OPTIONS", URL, preflight, null);
        assertThat(pre.status()).isEqualTo(200);
        assertThat(pre.header("Access-Control-Allow-Credentials")).isEqualTo("true");
        assertThat(pre.header("Access-Control-Allow-Origin")).isEqualTo(ORIGIN);
    }

    /** TC-46: {@code Accept} không phải JSON vẫn trả JSON (thành công lẫn thất bại). */
    @Test
    void acceptHeaderIsIgnored() throws Exception {
        customer();
        for (String accept : new String[] {"text/html", "application/xml", "garbage", "*/*"}) {
            Map<String, String> h = headers();
            h.put("Accept", accept);
            Response ok = RealHttp.send(port, "POST", URL, h, body("customer01", PASSWORD));
            assertThat(ok.status()).as(accept).isEqualTo(200);
            assertThat(ok.header("Content-Type")).startsWith("application/json");
            Response bad = RealHttp.send(port, "POST", URL, h, body("customer01", OTHER_PASSWORD));
            assertThat(bad.status()).isEqualTo(401);
            assertThat(bad.header("Content-Type")).startsWith("application/json");
        }
    }

    /** TC-47: User-Agent rất dài không gây 500, được cắt còn 500 ký tự khi lưu sự kiện và refresh token. */
    @Test
    void veryLongUserAgentIsTruncated() throws Exception {
        customer();
        Map<String, String> h = headers();
        h.put("User-Agent", "U".repeat(3000));

        assertThat(RealHttp.send(port, "POST", URL, h, body("customer01", PASSWORD)).status()).isEqualTo(200);
        assertThat(RealHttp.send(port, "POST", URL, h, body("customer01", OTHER_PASSWORD)).status()).isEqualTo(401);

        assertThat(jdbc.queryForList("select length(user_agent) from identity.user_security_events", Integer.class))
                .containsOnly(500);
        assertThat(jdbc.queryForObject("select length(user_agent) from identity.refresh_tokens", Integer.class)).isEqualTo(500);
    }

    /** TC-48: lỗi DB tạm thời → 503 SERVICE_UNAVAILABLE; lỗi bất ngờ → 500; cả hai không lộ stack trace hay SQL. */
    @Test
    void infrastructureFailuresAre503Or500WithoutLeaks() throws Exception {
        customer();
        doThrow(new DataAccessResourceFailureException("could not connect to host db.internal select * from users"))
                .when(userRepository).findByIdentifier(any());
        Response unavailable = login("customer01", PASSWORD);
        assertError(unavailable, 503, "SERVICE_UNAVAILABLE");

        doThrow(new IllegalStateException("boom select password_hash from identity.users"))
                .when(userRepository).findByIdentifier(any());
        Response broken = login("customer01", PASSWORD);
        assertError(broken, 500, "INTERNAL_SERVER_ERROR");

        for (Response r : List.of(unavailable, broken)) {
            assertThat(r.body()).doesNotContain("Exception").doesNotContain("select").doesNotContain("boom")
                    .doesNotContain("db.internal").doesNotContain("at com.").doesNotContain("password_hash");
        }
        assertThat(logs.allText()).doesNotContain("db.internal").doesNotContain("customer01");
    }

    /** TC-49: {@code X-Forwarded-For} giả không đổi IP ghi trong sự kiện và refresh token (vẫn là địa chỉ socket). */
    @Test
    void forgedForwardedForIsIgnored() throws Exception {
        customer();
        Map<String, String> h = headers();
        h.put("X-Forwarded-For", "203.0.113.77");
        h.put("Forwarded", "for=203.0.113.78");
        h.put("X-Real-IP", "203.0.113.79");

        RealHttp.send(port, "POST", URL, h, body("customer01", OTHER_PASSWORD));
        RealHttp.send(port, "POST", URL, h, body("customer01", PASSWORD));

        assertThat(jdbc.queryForList("select distinct ip_address from identity.user_security_events", String.class))
                .containsExactly("127.0.0.1");
        assertThat(jdbc.queryForObject("select ip_address from identity.refresh_tokens", String.class)).isEqualTo("127.0.0.1");
    }
}
