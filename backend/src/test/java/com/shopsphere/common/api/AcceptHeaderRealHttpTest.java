package com.shopsphere.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.support.RealHttp;
import com.shopsphere.support.RealHttp.Response;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.filter.OncePerRequestFilter;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm bằng Tomcat nhúng thật và cấu hình thật của ứng dụng (kể cả chuỗi bảo mật thật) rằng giá trị {@code Accept}
 * của client không làm đổi status hay dạng bao của bất kỳ phản hồi nào (phát hiện F1 của qa, ticket 0027 Phase 2).
 * <p>
 * Ánh xạ TC (ticket 0027): TC-23 (mọi {@code Accept} x các tình huống 200/400/401/403/404/405/409/415/500) và TC-24
 * ({@code Instant} có nano giây ở {@code data} và {@code timestamp} qua HTTP thật).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AcceptHeaderRealHttpTest {

    /** PostgreSQL thật cho ngữ cảnh ứng dụng đầy đủ. */
    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Tiêu đề chỉ có trong test: có mặt thì request được coi là đã đăng nhập (để chạm nhánh 403 của chuỗi bảo mật thật). */
    static final String AUTH_HEADER = "X-Test-Authenticated";

    /** Nối dây chỉ cho test: mở {@code /api/v1/_test/**} và giả lập người đã đăng nhập bằng một tiêu đề. */
    @TestConfiguration
    static class TestWiring {

        /** Chuỗi ưu tiên cao chỉ cho đường dẫn thử; mọi đường dẫn khác đi qua chuỗi thật (denyAll). */
        @Bean
        @Order(1)
        SecurityFilterChain openTestChain(HttpSecurity http) throws Exception {
            http.securityMatcher("/api/v1/_test/**")
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(a -> a.anyRequest().permitAll());
            return http.build();
        }

        /**
         * Servlet filter chạy trước chuỗi bảo mật: khi có {@link #AUTH_HEADER} thì đặt ngữ cảnh đã xác thực vào thuộc tính
         * request, nơi {@code SecurityContextHolderFilter} (stateless) đọc ngữ cảnh; nhờ vậy chuỗi bảo mật thật xử lý
         * một người dùng đã đăng nhập bị {@code denyAll} và dùng {@code AccessDeniedHandler} thật.
         */
        @Bean
        FilterRegistrationBean<OncePerRequestFilter> fakeLoginFilter() {
            OncePerRequestFilter filter = new OncePerRequestFilter() {
                @Override
                protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                        FilterChain chain) throws java.io.IOException, jakarta.servlet.ServletException {
                    if (request.getHeader(AUTH_HEADER) != null) {
                        SecurityContext context = SecurityContextHolder.createEmptyContext();
                        context.setAuthentication(new TestingAuthenticationToken("tester", "n/a", "ROLE_TESTER"));
                        request.setAttribute("org.springframework.security.web.context."
                                + "RequestAttributeSecurityContextRepository.SPRING_SECURITY_CONTEXT", context);
                    }
                    chain.doFilter(request, response);
                }
            };
            FilterRegistrationBean<OncePerRequestFilter> bean = new FilterRegistrationBean<>(filter);
            bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return bean;
        }
    }

    /** Một tình huống: tên, phương thức, đường dẫn, có đăng nhập giả không, body, status và mã lỗi kỳ vọng ({@code null} = thành công). */
    record Scenario(String name, String method, String path, boolean login, String contentType, String body,
            int status, String errorCode) {
    }

    /** Các giá trị {@code Accept} cần thử; {@code null} nghĩa là không gửi header. */
    static final List<String> ACCEPTS = java.util.Arrays.asList(
            "application/xml", "text/plain", "text/html", "*/*", "application/json", "garbage", null);

    /** Các tình huống phủ 200, 400, 401, 403, 404, 405, 409, 415, 500. */
    static final List<Scenario> SCENARIOS = List.of(
            new Scenario("200 thành công", "GET", "/api/v1/_test/ok", false, null, null, 200, null),
            new Scenario("400 validation", "POST", "/api/v1/_test/validated", false, "application/json",
                    "{\"name\":\"\",\"password\":\"x\"}", 400, "VALIDATION_ERROR"),
            new Scenario("400 JSON sai", "POST", "/api/v1/_test/validated", false, "application/json", "{nope", 400,
                    "VALIDATION_ERROR"),
            new Scenario("401 chưa đăng nhập (chuỗi thật)", "GET", "/api/v1/anything", false, null, null, 401,
                    "UNAUTHORIZED"),
            new Scenario("403 đã đăng nhập nhưng bị chặn (chuỗi thật)", "GET", "/api/v1/anything", true, null, null,
                    403, "FORBIDDEN"),
            new Scenario("404 không tìm thấy", "GET", "/api/v1/_test/does-not-exist", false, null, null, 404,
                    "NOT_FOUND"),
            new Scenario("405 sai method", "POST", "/api/v1/_test/ok", false, "application/json", "{}", 405,
                    "METHOD_NOT_ALLOWED"),
            new Scenario("409 ApiException", "GET", "/api/v1/_test/domain-error", false, null, null, 409,
                    "USERNAME_ALREADY_EXISTS"),
            new Scenario("415 sai media type", "POST", "/api/v1/_test/validated", false, "text/plain", "hi", 415,
                    "UNSUPPORTED_MEDIA_TYPE"),
            new Scenario("500 ngoại lệ bất ngờ", "GET", "/api/v1/_test/boom", false, null, null, 500,
                    "INTERNAL_SERVER_ERROR"));

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper json;

    /** Tích Descartes {@code Accept} x tình huống. */
    static Stream<Arguments> matrix() {
        List<Arguments> all = new ArrayList<>();
        for (Scenario scenario : SCENARIOS) {
            for (String accept : ACCEPTS) {
                all.add(Arguments.of(scenario, accept));
            }
        }
        return all.stream();
    }

    /** Gửi một request thật tới Tomcat nhúng. */
    private Response send(Scenario s, String accept) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>();
        if (accept != null) {
            headers.put("Accept", accept);
        }
        if (s.login()) {
            headers.put(AUTH_HEADER, "1");
        }
        if (s.contentType() != null) {
            headers.put("Content-Type", s.contentType());
        }
        // 127.0.0.1 tường minh + báo lỗi rõ khi phản hồi không do ứng dụng này trả (ticket 0030, việc 9).
        return RealHttp.send(port, s.method(), s.path(), headers, s.body());
    }

    /** TC-23: với mọi giá trị Accept, status đúng, Content-Type JSON và body đúng dạng bao. */
    @ParameterizedTest(name = "{0} / Accept={1}")
    @MethodSource("matrix")
    void acceptHeaderNeverChangesStatusOrEnvelope(Scenario s, String accept) throws Exception {
        Response response = send(s, accept);

        assertThat(response.status()).as("status").isEqualTo(s.status());
        assertThat(response.header("Content-Type")).as("Content-Type").startsWith("application/json");
        JsonNode body = json.readTree(response.body());
        assertThat(body.get("timestamp").isTextual()).isTrue();
        if (s.errorCode() == null) {
            assertThat(body.get("success").asBoolean()).isTrue();
            assertThat(body.has("error")).isFalse();
        } else {
            assertThat(body.get("success").asBoolean()).isFalse();
            assertThat(body.get("error").get("code").asText()).isEqualTo(s.errorCode());
        }
    }

    /** TC-24: Instant có nano giây ra tối đa 3 chữ số thập phân, UTC có Z, ở cả data và timestamp. */
    @Test
    void instantsAreTruncatedToMillisInDataAndTimestamp() throws Exception {
        Response response = send(
                new Scenario("nanos", "GET", "/api/v1/_test/nanos", false, null, null, 200, null), null);

        JsonNode body = json.readTree(response.body());
        assertThat(body.get("data").get("at").asText()).isEqualTo("2026-01-02T03:04:05.123Z");
        assertThat(body.get("timestamp").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,3})?Z");
    }
}
