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
 * MDC của {@code DELETE /roles/{id}} (ticket 0046): {@code userId} do controller đặt phải được dọn sau mỗi request, kể cả khi request lỗi
 * (400 id, 400 body, 404, 403 system, 409), nếu không nó rò sang log của request kế tiếp trên cùng luồng Tomcat. Tomcat chạy đúng một luồng.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "server.tomcat.threads.max=1", "server.tomcat.threads.min-spare=1"})
@ActiveProfiles("test")
@Testcontainers
class RoleDeleteMdcCleanupIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired JwtTokenService jwtTokens;
    @Autowired JdbcTemplate jdbc;
    @LocalServerPort int port;

    private Map<String, String> headers(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return h;
    }

    /** {@code userId} của A chỉ có trên log lượt gọi của A (200, 404, 400, 403 system của A); request sau của B hoặc không token không mang nó. */
    @Test
    void userIdIsClearedAfterEveryDeleteRequest() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID victim = UUID.randomUUID();
        jdbc.update("insert into identity.roles (id, code, name, is_system, is_assignable) values (?, 'MDC_VICTIM', 'Mdc', false, true)", victim);
        String admin = jdbc.queryForObject("select id::text from identity.roles where code = 'ADMIN'", String.class);
        String tokenA = jwtTokens.issue(a, List.of("ADMIN"), List.of("role:manage")).value();
        String tokenB = jwtTokens.issue(b, List.of("ADMIN"), List.of("role:manage")).value();
        String missing = "/api/v1/roles/" + UUID.randomUUID();

        List<LogCapture.Entry> afterA;
        try (LogCapture logs = new LogCapture()) {
            assertThat(RealHttp.send(port, "DELETE", "/api/v1/roles/" + victim, headers(tokenA), null).status()).isEqualTo(200);
            assertThat(RealHttp.send(port, "DELETE", missing, headers(tokenA), null).status()).isEqualTo(404);
            assertThat(RealHttp.send(port, "DELETE", "/api/v1/roles/abc", headers(tokenA), null).status()).isEqualTo(400);
            assertThat(RealHttp.send(port, "DELETE", missing, headers(tokenA), "{}").status()).isEqualTo(400);
            assertThat(RealHttp.send(port, "DELETE", "/api/v1/roles/" + admin, headers(tokenA), null).status()).isEqualTo(403);
            int sizeAfterA = logs.entries().size();
            assertThat(logs.entries().stream().filter(e -> a.toString().equals(e.context().get("userId"))))
                    .as("lượt gọi của A phải có dòng mang userId (điều kiện tiên quyết)").isNotEmpty();

            assertThat(RealHttp.send(port, "DELETE", missing, Map.of(), null).status()).isEqualTo(401);
            assertThat(RealHttp.send(port, "DELETE", missing, headers(tokenB), null).status()).isEqualTo(404);
            assertThat(RealHttp.send(port, "DELETE", missing, headers(tokenB), null).status()).isEqualTo(404);

            afterA = List.copyOf(logs.entries()).subList(sizeAfterA, logs.entries().size());
            assertThat(logs.entries().stream().map(LogCapture.Entry::thread)
                    .filter(t -> t.contains("http-nio")).distinct()).as("cùng một luồng Tomcat").hasSize(1);
        }

        jdbc.update("delete from identity.user_security_events where event_type = 'ROLE_DELETED'");
        jdbc.update("delete from identity.role_permissions where role_id = ?", victim);
        jdbc.update("delete from identity.roles where id = ?", victim);
        assertThat(afterA).isNotEmpty();
        assertThat(afterA).allSatisfy(e -> assertThat(e.context().get("userId"))
                .as("log '%s' của request sau không được mang userId của A", e.message()).isNotEqualTo(a.toString()));
    }
}
