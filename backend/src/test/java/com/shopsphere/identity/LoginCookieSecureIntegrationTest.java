package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.support.CaptchaTestSupport;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import com.shopsphere.support.RealHttp.Response;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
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
 * TC-30 (ticket 0031), phần cấu hình: khi {@code app.security.refresh-cookie-secure=true} và {@code refresh-token-days=1}
 * thì cookie refresh token có thêm {@code Secure} và {@code Max-Age} theo cấu hình (86400), các cờ khác giữ nguyên.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {"app.security.refresh-cookie-secure=true", "app.security.refresh-token-days=1"})
@ActiveProfiles("test")
@Testcontainers
class LoginCookieSecureIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired RecordingCaptchaAnswerGenerator answers;
    @LocalServerPort int port;

    /** Dọn dữ liệu đã tạo. */
    @AfterEach
    void clean() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
    }

    /** Cookie có Secure, Max-Age=86400, vẫn HttpOnly, Path và SameSite=Lax; hạn lưu trong DB theo cấu hình 1 ngày. */
    @Test
    void cookieIsSecureAndHonoursConfiguredLifetime() throws Exception {
        jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone) "
                + "values ('secure01', 'secure01@example.com', ?, 'Nguyễn Văn A', '0912345678')",
                encoder.encode("StrongPass123"));

        Response r = RealHttp.send(port, "POST", "/api/v1/auth/login",
                Map.of("Content-Type", "application/json"),
                CaptchaTestSupport.loginJson(port, answers, "secure01", "StrongPass123"));

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Set-Cookie")).startsWith("refresh_token=").contains("; Secure").contains("; HttpOnly")
                .contains("; Path=/api/v1/auth").contains("; SameSite=Lax").contains("; Max-Age=86400");
        assertThat(jdbc.queryForObject("select extract(epoch from expires_at - created_at) from identity.refresh_tokens",
                Double.class)).isBetween(86399.0, 86401.0);
    }
}
