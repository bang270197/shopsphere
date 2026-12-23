package com.shopsphere;

import static org.assertj.core.api.Assertions.assertThat;
import static com.shopsphere.support.TestClientMessageId.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test tích hợp nền của ứng dụng (ticket 0027/0028): Flyway tạo đủ schema theo module, không có người dùng mặc định
 * của Spring Security, mọi đường dẫn chưa mở đều bị chặn bằng 401 dạng bao, và health giữ dạng gốc của Actuator.
 * Chạy với Postgres 16 thật (Testcontainers) và MockMvc.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class ApplicationIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    /** Flyway tạo một schema cho mỗi module (identity, catalog, cart, orders, inventory, payment). */
    @Test
    void flywayCreatesOneSchemaPerModule() {
        List<String> schemas = jdbc.queryForList(
                "select schema_name from information_schema.schemata", String.class);
        assertThat(schemas).contains("identity", "catalog", "cart", "orders", "inventory", "payment");
    }

    @Autowired
    ApplicationContext context;

    /**
     * TC-60 (ticket 0028 Phase 2): không còn người dùng mặc định sinh sẵn của Spring Boot, tức là không có bean
     * {@code UserDetailsService} nào và vì thế không có dòng "Using generated security password" lúc khởi động.
     */
    @Test
    void noDefaultUserDetailsServiceExists() {
        assertThat(context.getBeanNamesForType(UserDetailsService.class)).isEmpty();
        assertThat(context.containsBean("inMemoryUserDetailsManager")).isFalse();
    }

    /** Basic auth với "user" và mật khẩu bất kỳ vẫn 401 dạng bao (không có tài khoản mặc định). */
    @Test
    void basicAuthIsNotAccepted() throws Exception {
        mvc.perform(get("/api/v1/anything").header("Authorization", "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    /** {@code GET /actuator/health} mở công khai và báo {@code UP}. */
    @Test
    void healthIsOpenAndUp() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    /** Đường dẫn khác chưa được mở bị từ chối 401 với đầy đủ dạng bao lỗi (không có {@code data}). */
    @Test
    void everythingElseIsDeniedWithEnvelope() throws Exception {
        mvc.perform(get("/api/v1/anything"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.error.message").exists())
                .andExpect(jsonPath("$.error.details").isMap())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    /** TC-14: health không bị bao (không có success/data), giữ nguyên dạng của Actuator. */
    @Test
    void healthIsNotWrappedInEnvelope() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(jsonPath("$.success").doesNotExist())
                .andExpect(jsonPath("$.data").doesNotExist());
    }
}
