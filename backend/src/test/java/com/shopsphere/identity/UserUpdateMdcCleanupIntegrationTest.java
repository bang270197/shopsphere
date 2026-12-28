package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.RealHttp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
 * MDC của {@code PATCH /users/{id}} (ticket 0040): {@code userId} do controller đặt phải được dọn sau mỗi request, kể cả khi
 * request lỗi (400 body sai, 404, 403 tự cập nhật), nếu không nó rò sang log của request kế tiếp trên cùng luồng Tomcat.
 * Tomcat chạy đúng một luồng nên mọi request dùng lại một luồng.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "server.tomcat.threads.max=1", "server.tomcat.threads.min-spare=1"})
@ActiveProfiles("test")
@Testcontainers
class UserUpdateMdcCleanupIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired JwtTokenService jwtTokens;
    @Autowired JdbcTemplate jdbc;
    @LocalServerPort int port;

    private Map<String, String> headers(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        h.put("Content-Type", "application/json");
        return h;
    }

    /** {@code userId} của A chỉ có trên log lượt gọi của A (kể cả sau lượt 400, 404, 403 của A); request sau của B hoặc không token không mang nó. */
    @Test
    void userIdIsClearedAfterEveryUpdateRequest() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID existing = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone) "
                + "values (?, 'mdcuser', 'mdcuser@example.com', 'x', 'Người Dùng', '0912345678')", existing);
        // A phải tồn tại để lượt tự cập nhật ra 403 (404 đến trước 403 SELF theo ADR 0026 điểm 3).
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone) "
                + "values (?, 'mdcadmin', 'mdcadmin@example.com', 'x', 'Quản Trị', '0912345679')", a);
        String path = "/api/v1/users/" + UUID.randomUUID();
        String tokenA = jwtTokens.issue(a, List.of("ADMIN"), List.of("user:update")).value();
        String tokenB = jwtTokens.issue(b, List.of("ADMIN"), List.of("user:update")).value();
        String body = "{\"email\":\"changed@example.com\"}";

        List<LogCapture.Entry> afterA;
        try (LogCapture logs = new LogCapture()) {
            assertThat(RealHttp.send(port, "PATCH", "/api/v1/users/" + existing, headers(tokenA), body).status())
                    .isEqualTo(200);
            assertThat(RealHttp.send(port, "PATCH", path, headers(tokenA), body).status()).isEqualTo(404);
            assertThat(RealHttp.send(port, "PATCH", "/api/v1/users/abc", headers(tokenA), body).status()).isEqualTo(400);
            assertThat(RealHttp.send(port, "PATCH", "/api/v1/users/" + existing, headers(tokenA), "{}").status())
                    .isEqualTo(400);
            assertThat(RealHttp.send(port, "PATCH", "/api/v1/users/" + a, headers(tokenA), body).status()).isEqualTo(403);
            int sizeAfterA = logs.entries().size();
            assertThat(logs.entries().stream().filter(e -> a.toString().equals(e.context().get("userId"))))
                    .as("lượt gọi của A phải có dòng mang userId (điều kiện tiên quyết)").isNotEmpty();

            assertThat(RealHttp.send(port, "PATCH", path, Map.of("Content-Type", "application/json"), body).status())
                    .isEqualTo(401);
            assertThat(RealHttp.send(port, "PATCH", path, headers(tokenB), body).status()).isEqualTo(404);
            assertThat(RealHttp.send(port, "PATCH", path, headers(tokenB), body).status()).isEqualTo(404);

            afterA = List.copyOf(logs.entries()).subList(sizeAfterA, logs.entries().size());
            assertThat(logs.entries().stream().map(LogCapture.Entry::thread)
                    .filter(t -> t.contains("http-nio")).distinct()).as("cùng một luồng Tomcat").hasSize(1);
        }

        jdbc.update("delete from identity.user_security_events where user_id = ?", existing);
        jdbc.update("delete from identity.users where id in (?, ?)", existing, a);
        assertThat(afterA).isNotEmpty();
        assertThat(afterA).allSatisfy(e -> assertThat(e.context().get("userId"))
                .as("log '%s' của request sau không được mang userId của A", e.message()).isNotEqualTo(a.toString()));
    }
}
