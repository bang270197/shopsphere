package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** CAP-24 (ticket 0035): trần 3 challenge; đầy và chưa hết hạn → 503; sau khi hết hạn → 200 trở lại. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "app.captcha.max-challenges=3")
@ActiveProfiles("test")
@Testcontainers
@Import(CaptchaStoreFullIntegrationTest.TestClockConfig.class)
class CaptchaStoreFullIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Đồng hồ tua được. */
    @TestConfiguration
    static class TestClockConfig {

        /** Đồng hồ tua được, ưu tiên hơn đồng hồ hệ thống. */
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MutableClock clock;
    @LocalServerPort int port;

    /** Trả đồng hồ về giờ thật. */
    @AfterEach
    void tearDown() {
        clock.useSystemTime();
    }

    private Response generate() throws Exception {
        return RealHttp.send(port, "POST", "/api/v1/auth/captcha", Map.of(), null);
    }

    /** Ba lần đầu 200, lần bốn 503; 301 giây sau, challenge cũ được dọn và 200 lại. */
    @Test
    void fullStoreReturns503UntilChallengesExpire() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(generate().status()).isEqualTo(200);
        }
        Response full = generate();
        assertThat(full.status()).isEqualTo(503);
        assertThat(JSON.readTree(full.body()).path("error").path("code").asText()).isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(full.body()).doesNotContain("data:image");

        clock.advance(Duration.ofSeconds(301));
        assertThat(generate().status()).isEqualTo(200);
    }
}
