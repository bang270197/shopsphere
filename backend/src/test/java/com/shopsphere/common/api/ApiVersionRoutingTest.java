package com.shopsphere.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static com.shopsphere.support.TestClientMessageId.get;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.config.ApiPrefixConfig;
import com.shopsphere.common.config.ClockConfig;
import com.shopsphere.common.config.SupportedApiVersions;
import com.shopsphere.common.security.SecurityConfig;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Chứng minh cơ chế {@code @ApiVersion} (ADR 0017): controller thử v1 (không annotation) và v2 ({@code @ApiVersion(2)})
 * chạy cạnh nhau, mỗi bên ở tiền tố riêng và không ảnh hưởng nhau. Hai controller chỉ tồn tại trong test (lớp lồng),
 * và danh sách phiên bản được mở rộng thành {@code {1, 2}} CHỈ ở đây; mặc định production vẫn là {@code {1}}.
 * <p>
 * Ánh xạ TC (ticket 0029): đường dẫn đúng phiên bản, không rò sang phiên bản kia, phiên bản chưa hỗ trợ không bị mở.
 */
@WebMvcTest(controllers = {ApiVersionRoutingTest.V1Controller.class, ApiVersionRoutingTest.V2Controller.class})
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ClockConfig.class, ApiResponseFactory.class, ApiPrefixConfig.class, ApiVersionRoutingTest.TestWiring.class,
        ApiVersionRoutingTest.V1Controller.class, ApiVersionRoutingTest.V2Controller.class})
class ApiVersionRoutingTest {

    /** Nối dây chỉ cho test: mở thêm phiên bản 2 và chain mở {@code /api/v1/**}, {@code /api/v2/**} để chạm MVC. */
    @TestConfiguration
    static class TestWiring {

        /** Danh sách phiên bản hỗ trợ của riêng test này. */
        @Bean
        SupportedApiVersions supportedApiVersions() {
            return new SupportedApiVersions(List.of(1, 2));
        }

        /** Chain ưu tiên cao: cho request v1 và v2 đi qua bảo mật để chạm MVC (v3 vẫn đi qua chain thật). */
        @Bean
        @Order(1)
        SecurityFilterChain openVersionsChain(HttpSecurity http) throws Exception {
            http.securityMatcher("/api/v1/**", "/api/v2/**")
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(a -> a.anyRequest().permitAll());
            return http.build();
        }
    }

    /** Controller v1 thử: không có {@code @ApiVersion} nên mặc định phiên bản 1. */
    @RestController
    @RequestMapping("/_ver")
    static class V1Controller extends BaseController {

        /** Đường dẫn có ở cả hai phiên bản. */
        @GetMapping("/both")
        ResponseEntity<ApiResponse<Map<String, String>>> both() {
            return success(Map.of("served", "v1"));
        }

        /** Đường dẫn chỉ có ở v1. */
        @GetMapping("/only-v1")
        ResponseEntity<ApiResponse<Map<String, String>>> onlyV1() {
            return success(Map.of("served", "v1"));
        }
    }

    /** Controller v2 thử: {@code @ApiVersion(2)}, cùng {@code @RequestMapping} với v1. */
    @RestController
    @RequestMapping("/_ver")
    @ApiVersion(2)
    static class V2Controller extends BaseController {

        /** Đường dẫn có ở cả hai phiên bản. */
        @GetMapping("/both")
        ResponseEntity<ApiResponse<Map<String, String>>> both() {
            return success(Map.of("served", "v2"));
        }

        /** Đường dẫn chỉ có ở v2. */
        @GetMapping("/only-v2")
        ResponseEntity<ApiResponse<Map<String, String>>> onlyV2() {
            return success(Map.of("served", "v2"));
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    /** Gọi GET, kiểm status, trả body JSON đã giải mã UTF-8. */
    private JsonNode call(String path, int expectedStatus) throws Exception {
        MvcResult result = mvc.perform(get(path)).andReturn();
        assertThat(result.getResponse().getStatus()).as(path).isEqualTo(expectedStatus);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** Controller không có annotation chạy ở {@code /api/v1}, controller {@code @ApiVersion(2)} chạy ở {@code /api/v2}. */
    @Test
    void sameMappingServedPerVersionByItsOwnController() throws Exception {
        assertThat(call("/api/v1/_ver/both", 200).get("data").get("served").asText()).isEqualTo("v1");
        assertThat(call("/api/v2/_ver/both", 200).get("data").get("served").asText()).isEqualTo("v2");
    }

    /** Controller v1 không bị ảnh hưởng: endpoint riêng của v1 vẫn chạy ở v1. */
    @Test
    void v1ControllerUnaffectedByV2() throws Exception {
        assertThat(call("/api/v1/_ver/only-v1", 200).get("success").asBoolean()).isTrue();
    }

    /** Endpoint riêng của v2 chạy ở v2. */
    @Test
    void v2OnlyEndpointServedAtV2() throws Exception {
        assertThat(call("/api/v2/_ver/only-v2", 200).get("data").get("served").asText()).isEqualTo("v2");
    }

    /** Đường dẫn của phiên bản này không tồn tại ở phiên bản kia: 404 đúng dạng bao (hành vi thực tế). */
    @Test
    void pathOfOtherVersionIs404InEnvelope() throws Exception {
        JsonNode v1OnV2 = call("/api/v2/_ver/only-v1", 404);
        JsonNode v2OnV1 = call("/api/v1/_ver/only-v2", 404);

        for (JsonNode body : List.of(v1OnV2, v2OnV1)) {
            assertThat(body.get("success").asBoolean()).isFalse();
            assertThat(body.get("error").get("code").asText()).isEqualTo("NOT_FOUND");
        }
    }

    /** Controller v2 không còn ở đường dẫn không có tiền tố: tiền tố luôn được thêm. */
    @Test
    void controllersAreNotServedWithoutPrefix() throws Exception {
        assertThat(mvc.perform(get("/_ver/both")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    /** Phiên bản chưa hỗ trợ không bị mở âm thầm: {@code /api/v3/**} rơi vào chain thật và nhận 401 dạng bao. */
    @Test
    void unsupportedVersionPathIsDeniedByRealChain() throws Exception {
        JsonNode body = call("/api/v3/_ver/both", 401);

        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("error").get("code").asText()).isEqualTo("UNAUTHORIZED");
    }
}
