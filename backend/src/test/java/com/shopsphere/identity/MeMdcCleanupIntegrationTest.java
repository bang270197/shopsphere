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
 * ME-26 (ticket 0033), phần MDC: {@code userId} do controller {@code /me} đặt phải được dọn sau mỗi request, kể cả khi
 * request lỗi, nếu không nó rò sang log của request kế tiếp trên cùng luồng Tomcat. Tomcat chạy đúng một luồng
 * ({@code server.tomcat.threads.max=1}) nên mọi request dùng lại một luồng.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "server.tomcat.threads.max=1", "server.tomcat.threads.min-spare=1"})
@ActiveProfiles("test")
@Testcontainers
class MeMdcCleanupIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String URL = "/api/v1/auth/me";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService jwtTokens;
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
        jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone, status, "
                + "password_changed_at) values (?, ?, 'x', 'Nguyễn Văn A', '0912345678', 'ACTIVE', now())",
                username, username + "@example.com");
        return jdbc.queryForObject("select id from identity.users where username = ?", UUID.class, username);
    }

    private Response callMe(String token) throws Exception {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return RealHttp.send(port, "GET", URL, h, null);
    }

    /** {@code userId} của A chỉ có trên log của lượt gọi /me của A; các request sau (401, 200 của B) không mang nó. */
    @Test
    void userIdIsClearedAfterEveryMeRequest() throws Exception {
        UUID a = user("mea01");
        UUID b = user("meb01");
        String tokenA = jwtTokens.issue(a, List.of(), List.of()).value();
        String tokenB = jwtTokens.issue(b, List.of(), List.of()).value();

        List<LogCapture.Entry> afterA;
        try (LogCapture logs = new LogCapture()) {
            assertThat(callMe(tokenA).status()).isEqualTo(200);
            int sizeAfterA = logs.entries().size();
            assertThat(logs.entries().stream().filter(e -> a.toString().equals(e.context().get("userId"))))
                    .as("lượt gọi /me của A phải có dòng mang userId (điều kiện tiên quyết)").isNotEmpty();

            Response missing = RealHttp.send(port, "GET", URL, Map.of(), null);
            assertThat(JSON.readTree(missing.body()).path("error").path("code").asText())
                    .isEqualTo(ErrorCode.MISSING_ACCESS_TOKEN.getCode());
            assertThat(callMe("garbage").status()).isEqualTo(401);
            assertThat(RealHttp.send(port, "GET", "/api/v1/anything", Map.of(), null).status()).isEqualTo(401);
            assertThat(callMe(tokenB).status()).isEqualTo(200);
            assertThat(callMe(tokenB).status()).isEqualTo(200);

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
