package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * CP-01 (ticket 0034), phần cấu hình: khi {@code app.security.refresh-cookie-secure=true} thì cookie xóa refresh token
 * có {@code Secure} (cùng thuộc tính với lúc đăng nhập, ADR 0020), các thuộc tính khác giữ nguyên.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {"app.security.refresh-cookie-secure=true"})
@ActiveProfiles("test")
@Testcontainers
class ChangePasswordCookieSecureIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService jwtTokens;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;
    @LocalServerPort int port;

    /** Dọn sự kiện đã ghi. */
    @AfterEach
    void clean() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.users");
    }

    /** Cookie xóa có Secure, HttpOnly, Path, SameSite=Lax và Max-Age=0. */
    @Test
    void clearingCookieIsSecureWhenConfigured() throws Exception {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status) "
                + "values (?, 'cookie01', 'cookie01@example.com', ?, 'Nguyễn Văn A', '0912345678', 'ACTIVE')", id,
                encoder.encode("StrongPass123"));
        String token = jwtTokens.issue(id, List.of(), List.of()).value();

        Response r = RealHttp.send(port, "POST", "/api/v1/auth/change-password",
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json"),
                "{\"currentPassword\":\"StrongPass123\",\"newPassword\":\"NewPassword456\","
                        + "\"confirmNewPassword\":\"NewPassword456\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Set-Cookie")).startsWith("refresh_token=;").contains("; Secure").contains("; HttpOnly")
                .contains("; Path=/api/v1/auth").contains("; SameSite=Lax").contains("Max-Age=0");
    }
}
