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
 * TC-18 (ticket 0032), phần cấu hình: khi {@code app.security.refresh-cookie-secure=true} thì cookie xóa refresh token
 * có {@code Secure} (cùng thuộc tính với lúc đăng nhập, ADR 0020), các thuộc tính khác giữ nguyên.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {"app.security.refresh-cookie-secure=true"})
@ActiveProfiles("test")
@Testcontainers
class LogoutCookieSecureIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService jwtTokens;
    @LocalServerPort int port;

    /** Dọn sự kiện đã ghi. */
    @AfterEach
    void clean() {
        jdbc.update("delete from identity.user_security_events");
    }

    /** Cookie xóa có Secure, HttpOnly, Path, SameSite=Lax và Max-Age=0. */
    @Test
    void clearingCookieIsSecureWhenConfigured() throws Exception {
        String token = jwtTokens.issue(UUID.randomUUID(), List.of(), List.of()).value();

        Response r = RealHttp.send(port, "POST", "/api/v1/auth/logout", Map.of("Authorization", "Bearer " + token), null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Set-Cookie")).startsWith("refresh_token=;").contains("; Secure").contains("; HttpOnly")
                .contains("; Path=/api/v1/auth").contains("; SameSite=Lax").contains("Max-Age=0");
    }
}
