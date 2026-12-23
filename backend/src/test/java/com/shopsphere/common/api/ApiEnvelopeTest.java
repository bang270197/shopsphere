package com.shopsphere.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static com.shopsphere.support.TestClientMessageId.get;
import static com.shopsphere.support.TestClientMessageId.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.error.GlobalExceptionHandler;
import com.shopsphere.common.security.SecurityConfig;
import com.shopsphere.support.LogCapture;
import org.apache.logging.log4j.Level;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Chứng minh dạng bao {@link ApiResponse} và {@link GlobalExceptionHandler} qua HTTP thật (MockMvc) với controller chỉ có
 * trong test. Mở {@code /api/**} bằng một filter chain chỉ có trong test để request tới được MVC; việc chặn 401/403
 * của cấu hình thật được kiểm ở {@code SecurityEnvelopeTest}.
 * <p>
 * Ánh xạ TC (ticket 0027): TC-06..TC-11, TC-13 (qua {@code @PreAuthorize}), TC-14, TC-15.
 */
@WebMvcTest(EnvelopeTestController.class)
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ApiEnvelopeTest.TestWiring.class})
class ApiEnvelopeTest {

    /** Thời điểm cố định để so khớp {@code timestamp} chính xác. */
    static final Instant NOW = Instant.parse("2026-12-23T03:04:05.678Z");

    /** Nối dây chỉ cho test: đồng hồ cố định và chain mở {@code /api/**}. */
    @TestConfiguration
    static class TestWiring {

        /** Đồng hồ cố định (thay cho bean đồng hồ thật). */
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        /** Chain ưu tiên cao: cho mọi request {@code /api/**} đi qua để chạm MVC. */
        @Bean
        @org.springframework.core.annotation.Order(1)
        SecurityFilterChain openApiChain(HttpSecurity http) throws Exception {
            http.securityMatcher("/api/**")
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(a -> a.anyRequest().permitAll());
            return http.build();
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    EnvelopeTestController controller;

    private LogCapture logs;

    /** Gắn appender để kiểm log lỗi bất ngờ. */
    @BeforeEach
    void attachLogAppender() {
        logs = new LogCapture();
    }

    /** Gỡ appender sau mỗi test. */
    @AfterEach
    void detachLogAppender() {
        logs.close();
    }

    /** Gọi request, kiểm status, trả body JSON đã giải mã UTF-8 (MockMvc mặc định ISO-8859-1 nên tự giải mã). */
    private JsonNode call(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        MvcResult result = mvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectedStatus);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** Tên các khóa ở mức gốc của JSON. */
    private static List<String> keys(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    /** TC-06, TC-15: thành công có đúng success, data, timestamp; không có error; thời gian ISO UTC có Z. */
    @Test
    void successIsWrappedWithoutErrorKey() throws Exception {
        JsonNode body = call(get("/api/v1/_test/ok"), 200);

        assertThat(keys(body)).containsExactlyInAnyOrder("success", "data", "timestamp");
        assertThat(body.get("success").asBoolean()).isTrue();
        assertThat(body.get("data").get("name").asText()).isEqualTo("demo");
        assertThat(body.get("data").get("at").asText()).isEqualTo("2026-01-02T03:04:05Z");
        assertThat(body.get("timestamp").asText()).isEqualTo("2026-12-23T03:04:05.678Z");
        assertThat(body.get("timestamp").isTextual()).isTrue();
    }

    /** TC-07: ApiException cho status theo ErrorCode, body lỗi đúng dạng, không có data, details là object rỗng. */
    @Test
    void apiExceptionBecomesErrorEnvelope() throws Exception {
        JsonNode body = call(get("/api/v1/_test/domain-error"), 409);

        assertThat(keys(body)).containsExactlyInAnyOrder("success", "error", "timestamp");
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(keys(body.get("error"))).containsExactlyInAnyOrder("code", "message", "details");
        assertThat(body.get("error").get("code").asText()).isEqualTo("USERNAME_ALREADY_EXISTS");
        assertThat(body.get("error").get("message").asText())
                .isEqualTo(ErrorCode.USERNAME_ALREADY_EXISTS.getMessage());
        assertThat(body.get("error").get("details").isObject()).isTrue();
        assertThat(body.get("error").get("details")).isEmpty();
        assertThat(body.get("timestamp").asText()).isEqualTo("2026-12-23T03:04:05.678Z");
    }

    /** TC-07: details của ApiException được trả đúng. */
    @Test
    void apiExceptionDetailsAreReturned() throws Exception {
        JsonNode body = call(get("/api/v1/_test/domain-error-details"), 400);

        assertThat(body.get("error").get("code").asText()).isEqualTo("PASSWORD_MISMATCH");
        assertThat(body.get("error").get("details").get("confirmPassword").asText()).isEqualTo("Không khớp");
    }

    /** TC-08: validation 400 liệt kê cả hai trường bằng thông điệp tiếng Việt, không chứa giá trị đã gửi. */
    @Test
    void validationErrorListsEveryFieldWithoutEchoingValues() throws Exception {
        JsonNode body = call(post("/api/v1/_test/validated").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"password\":\"LeakCheck7\"}"), 400);

        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("error").get("code").asText()).isEqualTo("VALIDATION_ERROR");
        JsonNode details = body.get("error").get("details");
        assertThat(keys(details)).containsExactlyInAnyOrder("name", "password");
        assertThat(details.get("name").asText()).isEqualTo(ErrorCode.VALIDATION_ERROR.getMessage());
        assertThat(body.toString()).doesNotContain("LeakCheck7");
        assertThat(controller.invocations()).isZero();
    }

    /** TC-09: JSON sai cú pháp là 400 VALIDATION_ERROR dạng bao, không lộ nội dung parser. */
    @Test
    void malformedJsonIsValidationError() throws Exception {
        JsonNode body = call(post("/api/v1/_test/validated").contentType(MediaType.APPLICATION_JSON)
                .content("{nope"), 400);

        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("error").get("code").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.get("error").get("details").isObject()).isTrue();
        assertThat(body.toString()).doesNotContain("nope").doesNotContain("JsonParseException");
    }

    /** TC-09: trường lạ (ví dụ roles) bị từ chối 400 và handler nghiệp vụ không được gọi. */
    @Test
    void unknownPropertyIsRejectedAndNothingRuns() throws Exception {
        int before = controller.invocations();
        JsonNode body = call(post("/api/v1/_test/validated").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"ok\",\"password\":\"12345678901234567890\",\"roles\":[\"ADMIN\"]}"), 400);

        assertThat(body.get("error").get("code").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.toString()).doesNotContain("ADMIN");
        assertThat(controller.invocations()).isEqualTo(before);
    }

    /** TC-09 (đối chứng): body hợp lệ đi qua bình thường. */
    @Test
    void validBodyPassesThrough() throws Exception {
        JsonNode body = call(post("/api/v1/_test/validated").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"ok\",\"password\":\"12345678901234567890\"}"), 200);

        assertThat(body.get("data").get("name").asText()).isEqualTo("ok");
    }

    /** TC-10: sai method là 405 METHOD_NOT_ALLOWED. */
    @Test
    void wrongMethodIs405() throws Exception {
        JsonNode body = call(post("/api/v1/_test/ok").contentType(MediaType.APPLICATION_JSON).content("{}"), 405);

        assertThat(body.get("error").get("code").asText()).isEqualTo("METHOD_NOT_ALLOWED");
        assertThat(body.get("success").asBoolean()).isFalse();
    }

    /** TC-10: Content-Type sai là 415 UNSUPPORTED_MEDIA_TYPE. */
    @Test
    void wrongContentTypeIs415() throws Exception {
        JsonNode body = call(post("/api/v1/_test/validated").contentType(MediaType.TEXT_PLAIN).content("x"), 415);

        assertThat(body.get("error").get("code").asText()).isEqualTo("UNSUPPORTED_MEDIA_TYPE");
    }

    /** TC-10: đường dẫn không có là 404 NOT_FOUND. */
    @Test
    void unknownPathIs404() throws Exception {
        JsonNode body = call(get("/api/v1/_test/missing"), 404);

        assertThat(body.get("error").get("code").asText()).isEqualTo("NOT_FOUND");
        assertThat(body.get("error").get("message").asText()).isEqualTo(ErrorCode.NOT_FOUND.getMessage());
    }

    /** TC-14: tiền tố là /api/v1; đường dẫn cũ /api/... không còn endpoint. */
    @Test
    void onlyVersionedPrefixServesTheEndpoint() throws Exception {
        call(get("/api/v1/_test/ok"), 200);
        JsonNode body = call(get("/api/_test/ok"), 404);
        assertThat(body.get("error").get("code").asText()).isEqualTo("NOT_FOUND");
    }

    /** TC-11: ngoại lệ bất ngờ là 500 INTERNAL_SERVER_ERROR, không lộ chi tiết, có log mức error kèm exception. */
    @Test
    void unexpectedExceptionIs500WithoutLeakingAndIsLogged() throws Exception {
        JsonNode body = call(get("/api/v1/_test/boom"), 500);

        assertThat(body.get("error").get("code").asText()).isEqualTo("INTERNAL_SERVER_ERROR");
        assertThat(body.toString()).doesNotContain("secret detail").doesNotContain("IllegalStateException")
                .doesNotContain("at com.shopsphere");
        assertThat(logs.from(GlobalExceptionHandler.class.getName())).anySatisfy(event -> {
            assertThat(event.level()).isEqualTo(Level.ERROR);
            assertThat(event.thrown().getMessage()).isEqualTo("secret detail");
        });
    }

    /** TC-13: đã đăng nhập nhưng thiếu quyền khi gọi @PreAuthorize là 403 FORBIDDEN dạng bao. */
    @Test
    void missingAuthorityIs403Envelope() throws Exception {
        JsonNode body = call(get("/api/v1/_test/secure").with(user("alice").authorities()), 403);

        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("error").get("code").asText()).isEqualTo("FORBIDDEN");
    }

    /** Chưa đăng nhập mà gặp @PreAuthorize là 401 UNAUTHORIZED (không phải 403). */
    @Test
    void anonymousOnProtectedMethodIs401Envelope() throws Exception {
        JsonNode body = call(get("/api/v1/_test/secure"), 401);

        assertThat(body.get("error").get("code").asText()).isEqualTo("UNAUTHORIZED");
    }
}
