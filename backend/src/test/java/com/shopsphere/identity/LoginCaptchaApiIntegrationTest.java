package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.captcha.CaptchaStore;
import com.shopsphere.common.captcha.CaptchaStoreException;
import com.shopsphere.support.CaptchaTestSupport;
import com.shopsphere.support.CaptchaTestSupport.Captcha;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import java.time.Duration;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp thật cho CAPTCHA trong {@code POST /api/v1/auth/login} v2.0 (ticket 0035): CAP-10..21, CAP-23, CAP-25.
 * Ứng dụng đầy đủ + Postgres 16 thật + HTTP thật. Đáp án lấy qua hook test; thời gian hết hạn dùng {@link MutableClock}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Import(LoginCaptchaApiIntegrationTest.TestClockConfig.class)
class LoginCaptchaApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Thay đồng hồ ứng dụng bằng {@link MutableClock}. */
    @TestConfiguration
    static class TestClockConfig {

        /** Đồng hồ tua được, ưu tiên hơn đồng hồ hệ thống. */
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    private static final String URL = "/api/v1/auth/login";
    private static final String PASSWORD = "StrongPass123";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired MutableClock clock;
    @Autowired RecordingCaptchaAnswerGenerator answers;
    @MockitoSpyBean CaptchaStore store;
    @LocalServerPort int port;

    private LogCapture logs;

    /** Dọn dữ liệu, trả đồng hồ về giờ thật, bắt log, gỡ giả lập store. */
    @BeforeEach
    void setUp() {
        wipe();
        reset(store);
        clock.useSystemTime();
        logs = new LogCapture();
    }

    /** Gỡ bộ bắt log, dọn dữ liệu. */
    @AfterEach
    void tearDown() {
        logs.close();
        clock.useSystemTime();
        wipe();
    }

    private void wipe() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
    }

    /** Tạo người dùng CUSTOMER giả với trạng thái cho trước. */
    private UUID createUser(String username, String status) {
        jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone, status, "
                + "password_changed_at) values (?, ?, ?, 'Nguyễn Văn A', '0912345678', ?, now())",
                username, username + "@example.com", encoder.encode(PASSWORD), status);
        UUID id = jdbc.queryForObject("select id from identity.users where username = ?", UUID.class, username);
        jdbc.update("insert into identity.user_roles (user_id, role_id) "
                + "select ?, id from identity.roles where code = 'CUSTOMER' and deleted_at is null", id);
        return id;
    }

    private Captcha captcha() throws Exception {
        return CaptchaTestSupport.fetch(port, answers);
    }

    private Response login(String identifier, String password, Object captchaId, Object captchaAnswer) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("identifier", identifier);
        m.put("password", password);
        if (captchaId != null) {
            m.put("captchaId", captchaId);
        }
        if (captchaAnswer != null) {
            m.put("captchaAnswer", captchaAnswer);
        }
        return RealHttp.send(port, "POST", URL, Map.of("Content-Type", "application/json"), JSON.writeValueAsString(m));
    }

    private Response login(String identifier, String password, Captcha c) throws Exception {
        return login(identifier, password, c.id(), c.answer());
    }

    private static String code(Response r) throws Exception {
        return JSON.readTree(r.body()).path("error").path("code").asText();
    }

    private int attempts(String username) {
        return jdbc.queryForObject("select failed_login_attempts from identity.users where username = ?", Integer.class,
                username);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from identity." + table, Integer.class);
    }

    /** CAP-10: CAPTCHA đúng + user/mật khẩu đúng → 200 như 0031 (token JSON, cookie refresh). */
    @Test
    void validCaptchaAndCredentialsLogIn() throws Exception {
        createUser("captcha01", "ACTIVE");

        Response r = login("captcha01", PASSWORD, captcha());

        assertThat(r.status()).isEqualTo(200);
        JsonNode data = JSON.readTree(r.body()).path("data");
        assertThat(data.path("accessToken").asText()).isNotBlank();
        assertThat(r.header("Set-Cookie")).startsWith("refresh_token=").contains("HttpOnly");
    }

    /** CAP-11: đáp án viết thường/hoa lẫn lộn vẫn qua. */
    @Test
    void answerIsCaseInsensitive() throws Exception {
        createUser("captcha01", "ACTIVE");
        answers.forceNext("ABCDEF");
        Captcha c = captcha();

        assertThat(login("captcha01", PASSWORD, c.id(), "aBcDeF").status()).isEqualTo(200);
    }

    /** CAP-12: thiếu/rỗng/sai định dạng captchaId hoặc captchaAnswer → 400 CAPTCHA_REQUIRED; không tra user. */
    @Test
    void missingOrMalformedCaptchaFieldsAreRequired() throws Exception {
        createUser("captcha01", "ACTIVE");
        Captcha c = captcha();
        List<Response> responses = List.of(
                login("captcha01", PASSWORD, null, null),
                login("captcha01", PASSWORD, null, c.answer()),
                login("captcha01", PASSWORD, c.id(), null),
                login("captcha01", PASSWORD, "", c.answer()),
                login("captcha01", PASSWORD, c.id(), ""),
                login("captcha01", PASSWORD, "   ", c.answer()),
                login("captcha01", PASSWORD, "khong-phai-uuid", c.answer()));
        for (Response r : responses) {
            assertThat(r.status()).isEqualTo(400);
            assertThat(code(r)).isEqualTo("CAPTCHA_REQUIRED");
        }
        assertThat(attempts("captcha01")).isZero();
        assertThat(count("user_security_events")).isZero();
        // Thiếu trường không tiêu thụ: challenge đó vẫn dùng được.
        assertThat(login("captcha01", PASSWORD, c).status()).isEqualTo(200);
    }

    /** CAP-13: đáp án sai → 400 CAPTCHA_INVALID; không đổi đếm sai, không khóa, không sự kiện, không refresh token. */
    @Test
    void wrongAnswerIsInvalidAndLeavesNoTrace() throws Exception {
        createUser("captcha01", "ACTIVE");
        answers.forceNext("ABCDEF");
        Captcha c = captcha();

        Response r = login("captcha01", PASSWORD, c.id(), "ZZZZZZ");

        assertThat(r.status()).isEqualTo(400);
        assertThat(code(r)).isEqualTo("CAPTCHA_INVALID");
        assertThat(JSON.readTree(r.body()).path("error").path("message").asText())
                .isEqualTo("CAPTCHA không đúng hoặc đã hết hạn");
        assertThat(attempts("captcha01")).isZero();
        assertThat(jdbc.queryForObject("select status from identity.users where username='captcha01'", String.class))
                .isEqualTo("ACTIVE");
        assertThat(count("user_security_events")).isZero();
        assertThat(count("refresh_tokens")).isZero();
        assertThat(r.headers().allValues("Set-Cookie")).isEmpty();
    }

    /** CAP-14: captchaId không tồn tại → cùng mã và cùng thông điệp với đáp án sai. */
    @Test
    void unknownCaptchaIdLooksIdenticalToWrongAnswer() throws Exception {
        createUser("captcha01", "ACTIVE");
        answers.forceNext("ABCDEF");
        Captcha c = captcha();
        Response wrong = login("captcha01", PASSWORD, c.id(), "ZZZZZZ");

        Response unknown = login("captcha01", PASSWORD, UUID.randomUUID().toString(), "ABCDEF");

        assertThat(unknown.status()).isEqualTo(400);
        assertThat(code(unknown)).isEqualTo("CAPTCHA_INVALID");
        assertThat(JSON.readTree(unknown.body()).path("error")).isEqualTo(JSON.readTree(wrong.body()).path("error"));
    }

    /** CAP-15: dùng lại challenge đã dùng thành công → CAPTCHA_INVALID. */
    @Test
    void usedChallengeCannotBeReused() throws Exception {
        createUser("captcha01", "ACTIVE");
        Captcha c = captcha();
        assertThat(login("captcha01", PASSWORD, c).status()).isEqualTo(200);

        Response again = login("captcha01", PASSWORD, c);

        assertThat(again.status()).isEqualTo(400);
        assertThat(code(again)).isEqualTo("CAPTCHA_INVALID");
    }

    /** CAP-16: CAPTCHA đúng, mật khẩu sai → 401 INVALID_CREDENTIALS, đếm sai +1; challenge đã bị tiêu thụ. */
    @Test
    void wrongPasswordAfterValidCaptchaCountsAndConsumes() throws Exception {
        createUser("captcha01", "ACTIVE");
        Captcha c = captcha();

        Response r = login("captcha01", "WrongPass456", c);

        assertThat(r.status()).isEqualTo(401);
        assertThat(code(r)).isEqualTo("INVALID_CREDENTIALS");
        assertThat(attempts("captcha01")).isEqualTo(1);
        Response retry = login("captcha01", PASSWORD, c);
        assertThat(code(retry)).isEqualTo("CAPTCHA_INVALID");
        assertThat(attempts("captcha01")).isEqualTo(1);
    }

    /** CAP-17: sai trước rồi dùng lại challenge với đáp án đúng → vẫn INVALID (đã tiêu thụ dù sai). */
    @Test
    void wrongAttemptConsumesTheChallenge() throws Exception {
        createUser("captcha01", "ACTIVE");
        answers.forceNext("ABCDEF");
        Captcha c = captcha();

        assertThat(code(login("captcha01", PASSWORD, c.id(), "ZZZZZZ"))).isEqualTo("CAPTCHA_INVALID");
        assertThat(code(login("captcha01", PASSWORD, c.id(), "ABCDEF"))).isEqualTo("CAPTCHA_INVALID");
    }

    /** CAP-18: quá 300 giây → CAPTCHA_INVALID và store không còn challenge (lần sau cũng INVALID). */
    @Test
    void expiredChallengeIsInvalid() throws Exception {
        createUser("captcha01", "ACTIVE");
        Captcha c = captcha();
        clock.advance(Duration.ofSeconds(301));

        Response r = login("captcha01", PASSWORD, c);

        assertThat(r.status()).isEqualTo(400);
        assertThat(code(r)).isEqualTo("CAPTCHA_INVALID");
        assertThat(attempts("captcha01")).isZero();
        clock.useSystemTime();
        assertThat(code(login("captcha01", PASSWORD, c))).isEqualTo("CAPTCHA_INVALID");
    }

    /** CAP-19: 12 request đồng thời cùng challenge đúng → đúng một request qua bước CAPTCHA. */
    @Test
    void concurrentVerifiesLetAtMostOneThrough() throws Exception {
        createUser("captcha01", "ACTIVE");
        Captcha c = captcha();
        int threads = 12;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Response>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Callable<Response> task = () -> {
                start.await();
                return login("captcha01", PASSWORD, c);
            };
            futures.add(pool.submit(task));
        }
        start.countDown();
        int ok = 0;
        int invalid = 0;
        for (Future<Response> f : futures) {
            Response r = f.get();
            if (r.status() == 200) {
                ok++;
            } else if (code(r).equals("CAPTCHA_INVALID")) {
                invalid++;
            }
        }
        pool.shutdownNow();
        assertThat(ok).isEqualTo(1);
        assertThat(invalid).isEqualTo(threads - 1);
    }

    /** CAP-20: user đang LOCKED, CAPTCHA đúng + mật khẩu đúng → hành vi khóa của 0031 (423); CAPTCHA bị tiêu thụ. */
    @Test
    void lockedAccountKeepsLockBehaviourAndConsumesCaptcha() throws Exception {
        createUser("captcha01", "ACTIVE");
        jdbc.update("update identity.users set status='LOCKED', locked_until = now() + interval '10 minutes' "
                + "where username='captcha01'");
        Captcha c = captcha();

        Response r = login("captcha01", PASSWORD, c);

        assertThat(r.status()).isEqualTo(423);
        assertThat(code(r)).isEqualTo("ACCOUNT_TEMPORARILY_LOCKED");
        assertThat(code(login("captcha01", PASSWORD, c))).isEqualTo("CAPTCHA_INVALID");
    }

    /** CAP-21: 20 lần CAPTCHA sai cho user thật → đếm sai, trạng thái không đổi, không khóa. */
    @Test
    void manyWrongCaptchasNeverTouchTheAccount() throws Exception {
        createUser("captcha01", "ACTIVE");
        for (int i = 0; i < 20; i++) {
            Captcha c = captcha();
            assertThat(code(login("captcha01", PASSWORD, c.id(), "NOPE" + i))).isEqualTo("CAPTCHA_INVALID");
        }
        assertThat(attempts("captcha01")).isZero();
        assertThat(jdbc.queryForObject("select status from identity.users where username='captcha01'", String.class))
                .isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select locked_until from identity.users where username='captcha01'",
                java.sql.Timestamp.class)).isNull();
        assertThat(count("user_security_events")).isZero();
        // Và vẫn đăng nhập được với CAPTCHA đúng.
        assertThat(login("captcha01", PASSWORD, captcha()).status()).isEqualTo(200);
    }

    /** CAP-23: store lỗi khi xác thực → 503 SERVICE_UNAVAILABLE. */
    @Test
    void storeFailureOnVerifyIs503() throws Exception {
        createUser("captcha01", "ACTIVE");
        Captcha c = captcha();
        doThrow(new CaptchaStoreException("giả lập")).when(store).take(any());

        Response r = login("captcha01", PASSWORD, c);

        assertThat(r.status()).isEqualTo(503);
        assertThat(code(r)).isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(attempts("captcha01")).isZero();
    }

    /** CAP-25: log sau các lần đăng nhập đúng/sai không có đáp án hay HMAC. */
    @Test
    void logsNeverContainAnswers() throws Exception {
        createUser("captcha01", "ACTIVE");
        answers.forceNext("ZQXWVU", "ZQXWVT");
        Captcha good = captcha();
        Captcha bad = captcha();
        login("captcha01", PASSWORD, bad.id(), "WRONG1");
        login("captcha01", PASSWORD, good);

        assertThat(logs.allText()).doesNotContain("ZQXWVU").doesNotContain("ZQXWVT").doesNotContain("WRONG1");
    }
}
