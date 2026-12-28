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
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * MDC của {@code GET /users} (ticket 0038): {@code userId} do controller đặt phải được dọn sau mỗi request, kể cả khi
 * request lỗi (400 validation), nếu không nó rò sang log của request kế tiếp trên cùng luồng Tomcat. Tomcat chạy đúng một
 * luồng nên mọi request dùng lại một luồng.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "server.tomcat.threads.max=1", "server.tomcat.threads.min-spare=1"})
@ActiveProfiles("test")
@Testcontainers
class UserListMdcCleanupIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired JwtTokenService jwtTokens;
    @LocalServerPort int port;

    private Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return h;
    }

    /** {@code userId} của A chỉ có trên log lượt gọi của A (kể cả lượt 400); request sau của B hoặc không token không mang nó. */
    @Test
    void userIdIsClearedAfterEveryListRequest() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        String tokenA = jwtTokens.issue(a, List.of("ADMIN"), List.of("user:read")).value();
        String tokenB = jwtTokens.issue(b, List.of("ADMIN"), List.of("user:read")).value();

        List<LogCapture.Entry> afterA;
        try (LogCapture logs = new LogCapture()) {
            assertThat(RealHttp.send(port, "GET", "/api/v1/users", bearer(tokenA), null).status()).isEqualTo(200);
            assertThat(RealHttp.send(port, "GET", "/api/v1/users?page=-1", bearer(tokenA), null).status()).isEqualTo(400);
            int sizeAfterA = logs.entries().size();
            assertThat(logs.entries().stream().filter(e -> a.toString().equals(e.context().get("userId"))))
                    .as("lượt gọi của A phải có dòng mang userId (điều kiện tiên quyết)").isNotEmpty();

            assertThat(RealHttp.send(port, "GET", "/api/v1/users", Map.of(), null).status()).isEqualTo(401);
            assertThat(RealHttp.send(port, "GET", "/api/v1/users", bearer(tokenB), null).status()).isEqualTo(200);
            assertThat(RealHttp.send(port, "GET", "/api/v1/users", bearer(tokenB), null).status()).isEqualTo(200);

            afterA = List.copyOf(logs.entries()).subList(sizeAfterA, logs.entries().size());
            assertThat(logs.entries().stream().map(LogCapture.Entry::thread)
                    .filter(t -> t.contains("http-nio")).distinct()).as("cùng một luồng Tomcat").hasSize(1);
        }

        assertThat(afterA).isNotEmpty();
        assertThat(afterA).allSatisfy(e -> assertThat(e.context().get("userId"))
                .as("log '%s' của request sau không được mang userId của A", e.message()).isNotEqualTo(a.toString()));
    }
}
