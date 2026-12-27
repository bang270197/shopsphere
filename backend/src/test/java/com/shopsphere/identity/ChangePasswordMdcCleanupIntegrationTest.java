package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.LogCapture;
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
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * CP-27 (ticket 0034), phần MDC: {@code userId} do controller đổi mật khẩu đặt phải được dọn sau mỗi request, kể cả khi
 * request lỗi, nếu không nó rò sang log của request kế tiếp trên cùng luồng Tomcat. Tomcat chạy đúng một luồng
 * ({@code server.tomcat.threads.max=1}) nên mọi request dùng lại một luồng.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "server.tomcat.threads.max=1", "server.tomcat.threads.min-spare=1"})
@ActiveProfiles("test")
@Testcontainers
class ChangePasswordMdcCleanupIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String URL = "/api/v1/auth/change-password";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService jwtTokens;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;
    @LocalServerPort int port;

    /** Dọn dữ liệu trước test. */
    @BeforeEach
    void setUp() {
        wipe();
    }

    /** Dọn dữ liệu sau test. */
    @AfterEach
    void tearDown() {
        wipe();
    }

    private void wipe() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
    }

    private UUID user(String username) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status) "
                + "values (?, ?, ?, ?, 'Nguyễn Văn A', '0912345678', 'ACTIVE')", id, username, username + "@example.com",
                encoder.encode("StrongPass123"));
        return id;
    }

    /** Đổi mật khẩu hợp lệ (mật khẩu hiện tại là StrongPass123). */
    private Response changeOk(String token) throws Exception {
        return change(token, "StrongPass123", "NewPassword456");
    }

    private Response change(String token, String current, String next) throws Exception {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        h.put("Content-Type", "application/json");
        return RealHttp.send(port, "POST", URL, h, "{\"currentPassword\":\"" + current + "\",\"newPassword\":\""
                + next + "\",\"confirmNewPassword\":\"" + next + "\"}");
    }

    /** {@code userId} của A chỉ có trên log của lượt đổi mật khẩu của A; các request sau (401, 200 của B) không mang nó. */
    @Test
    void userIdIsClearedAfterEveryChangePasswordRequest() throws Exception {
        UUID a = user("alice01");
        UUID b = user("bob01");
        String tokenA = jwtTokens.issue(a, List.of(), List.of()).value();
        String tokenB = jwtTokens.issue(b, List.of(), List.of()).value();

        List<LogCapture.Entry> afterA;
        try (LogCapture logs = new LogCapture()) {
            assertThat(changeOk(tokenA).status()).isEqualTo(200);
            int sizeAfterA = logs.entries().size();
            assertThat(logs.entries().stream().filter(e -> a.toString().equals(e.context().get("userId"))))
                    .as("lượt đổi mật khẩu của A phải có dòng mang userId (điều kiện tiên quyết)").isNotEmpty();

            Response missing = RealHttp.send(port, "POST", URL, Map.of("Content-Type", "application/json"), "{}");
            assertThat(JSON.readTree(missing.body()).path("error").path("code").asText())
                    .isEqualTo(ErrorCode.MISSING_ACCESS_TOKEN.getCode());
            assertThat(changeOk("garbage").status()).isEqualTo(401);
            assertThat(change(tokenB, "WrongPassword9", "NewPassword456").status()).isEqualTo(401); // lỗi ở service
            assertThat(RealHttp.send(port, "GET", "/api/v1/anything", Map.of(), null).status()).isEqualTo(401);
            assertThat(changeOk(tokenB).status()).isEqualTo(200);
            assertThat(change(tokenB, "NewPassword456", "Another-Pass-789").status()).isEqualTo(200);

            afterA = List.copyOf(logs.entries()).subList(sizeAfterA, logs.entries().size());
            assertThat(logs.entries().stream().map(LogCapture.Entry::thread)
                    .filter(t -> t.contains("http-nio")).distinct()).as("cùng một luồng Tomcat").hasSize(1);
        }

        assertThat(afterA).isNotEmpty();
        assertThat(afterA).allSatisfy(e -> assertThat(e.context().get("userId"))
                .as("log '%s' của request sau không được mang userId của A", e.message()).isNotEqualTo(a.toString()));
        assertThat(afterA.stream().filter(e -> e.context().containsKey("userId")))
                .allSatisfy(e -> assertThat(e.context()).containsEntry("userId", b.toString()));
    }
}
