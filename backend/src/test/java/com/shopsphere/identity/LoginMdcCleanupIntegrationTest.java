package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.support.CaptchaTestSupport;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * TC-53 (ticket 0031): {@code userId} trong MDC do controller đăng nhập đặt phải được dọn sau mỗi request, nếu không
 * nó rò sang log của request kế tiếp trên cùng luồng Tomcat. Test chạy HTTP thật với Tomcat đúng một luồng
 * ({@code server.tomcat.threads.max=1}) nên mọi request dùng lại cùng một luồng; log bắt bằng {@link LogCapture}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "server.tomcat.threads.max=1", "server.tomcat.threads.min-spare=1"})
@ActiveProfiles("test")
@Testcontainers
class LoginMdcCleanupIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String URL = "/api/v1/auth/login";
    private static final String PASSWORD = "StrongPass123";

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired RecordingCaptchaAnswerGenerator answers;
    @LocalServerPort int port;

    /** Dọn dữ liệu và tạo người dùng A. */
    @BeforeEach
    void setUp() {
        wipe();
    }

    /** Dọn dữ liệu sau test. */
    @AfterEach
    void tearDown() {
        wipe();
    }

    /** Xóa token, sự kiện, gán vai trò và người dùng (theo thứ tự khóa ngoại). */
    private void wipe() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
    }

    /** Tạo người dùng CUSTOMER ACTIVE (dữ liệu giả) và trả id. */
    private UUID createUser(String username) {
        jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone, status, "
                + "password_changed_at) values (?, ?, ?, 'Nguyễn Văn A', '0912345678', 'ACTIVE', now())",
                username, username + "@example.com", encoder.encode(PASSWORD));
        UUID id = jdbc.queryForObject("select id from identity.users where username = ?", UUID.class, username);
        jdbc.update("insert into identity.user_roles (user_id, role_id) "
                + "select ?, id from identity.roles where code = 'CUSTOMER' and deleted_at is null", id);
        return id;
    }

    /** Gửi một request đăng nhập qua HTTP thật. */
    private Response login(String identifier, String password) throws Exception {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        return RealHttp.send(port, "POST", URL, h,
                CaptchaTestSupport.loginJson(port, answers, identifier, password));
    }

    /**
     * TC-53: đăng nhập thành công của A đặt {@code userId}; các request sau trên cùng luồng (đăng nhập sai, user không
     * tồn tại, request không xác thực, thành công của B) không mang {@code userId} của A.
     */
    @Test
    void userIdIsClearedAfterEveryLoginRequest() throws Exception {
        UUID a = createUser("alice01");
        UUID b = createUser("bob0001");

        List<LogCapture.Entry> afterA;
        try (LogCapture logs = new LogCapture()) {
            assertThat(login("alice01", PASSWORD).status()).isEqualTo(200);
            int sizeAfterA = logs.entries().size();
            assertThat(logs.entries().stream().filter(e -> a.toString().equals(e.context().get("userId"))))
                    .as("request thành công của A phải có dòng mang userId (điều kiện tiên quyết của test)")
                    .isNotEmpty();

            assertThat(login("alice01", "WrongPass456").status()).isEqualTo(401);
            assertThat(login("ghost999", PASSWORD).status()).isEqualTo(401);
            assertThat(RealHttp.send(port, "GET", "/api/v1/anything", Map.of(), null).status()).isEqualTo(401);
            assertThat(login("bob0001", PASSWORD).status()).isEqualTo(200);
            assertThat(login("ghost999", PASSWORD).status()).isEqualTo(401);

            afterA = List.copyOf(logs.entries()).subList(sizeAfterA, logs.entries().size());
            // Điều kiện tiên quyết: mọi log đều do cùng một luồng Tomcat ghi, nên MDC rò được nếu không dọn.
            assertThat(logs.entries().stream().map(LogCapture.Entry::thread)
                    .filter(t -> t.contains("http-nio")).distinct()).hasSize(1);
        }

        assertThat(afterA).isNotEmpty();
        assertThat(afterA).allSatisfy(e -> assertThat(e.context().get("userId"))
                .as("log '%s' của request sau không được mang userId của A", e.message())
                .isNotEqualTo(a.toString()));
        // Chỉ dòng "Đăng nhập thành công" của chính B được mang userId, và là của B.
        assertThat(afterA.stream().filter(e -> e.context().containsKey("userId")))
                .allSatisfy(e -> {
                    assertThat(e.message()).contains("Đăng nhập thành công");
                    assertThat(e.context()).containsEntry("userId", b.toString());
                });
    }
}
