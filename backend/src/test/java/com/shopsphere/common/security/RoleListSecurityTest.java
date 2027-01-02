package com.shopsphere.common.security;

import static com.shopsphere.support.TestClientMessageId.withHeader;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.api.ApiResponseFactory;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.config.ClockConfig;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.service.AuthChangePasswordService;
import com.shopsphere.identity.service.AuthCurrentUserService;
import com.shopsphere.identity.service.AuthLoginService;
import com.shopsphere.identity.service.AuthLogoutService;
import com.shopsphere.identity.service.AuthRegistrationService;
import com.shopsphere.identity.service.CaptchaService;
import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.identity.service.RoleCreateService;
import com.shopsphere.identity.service.RoleDeleteService;
import com.shopsphere.identity.service.RoleListService;
import com.shopsphere.identity.service.RoleUpdateService;
import com.shopsphere.identity.service.UserDeleteService;
import com.shopsphere.identity.service.UserDetailService;
import com.shopsphere.identity.service.UserListService;
import com.shopsphere.identity.service.UserUpdateService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Bảo mật và hình dạng phản hồi của {@code GET /api/v1/roles} (ticket 0043, ADR 0029) với cấu hình bảo mật thật và controller
 * thật (service là mock): quyền {@code role:read} đọc từ claim {@code perms}; thứ tự 400 {@code CLIENT_MESSAGE_ID_INVALID} →
 * 401 → 403 → 200; method khác GET → 405 {@code Allow: GET} sau 401/403; {@code no-store}; query bị bỏ qua. Ánh xạ XR-02..07,
 * 13..17, 19, 20.
 */
@WebMvcTest
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ClockConfig.class})
class RoleListSecurityTest {

    @MockitoBean AuthRegistrationService registrationService;
    @MockitoBean AuthLoginService loginService;
    @MockitoBean AuthLogoutService logoutService;
    @MockitoBean AuthCurrentUserService currentUserService;
    @MockitoBean AuthChangePasswordService changePasswordService;
    @MockitoBean CaptchaService captchaService;
    @MockitoBean UserListService userListService;
    @MockitoBean UserDetailService userDetailService;
    @MockitoBean UserUpdateService userUpdateService;
    @MockitoBean UserDeleteService userDeleteService;
    @MockitoBean RoleListService roleListService;
    @MockitoBean RoleCreateService roleCreateService;
    @MockitoBean RoleUpdateService roleUpdateService;
    @MockitoBean RoleDeleteService roleDeleteService;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AppProperties props;
    @Autowired Clock clock;

    private static final Instant T0 = Instant.parse("2026-12-20T08:30:00Z");
    private static final String ROLES = "/api/v1/roles";
    private JwtTokenService tokens;

    @BeforeEach
    void setUp() {
        reset(roleListService);
        tokens = new JwtTokenService(props, clock);
        when(roleListService.list()).thenReturn(List.of(
                new RoleResponse(UUID.randomUUID(), "ADMIN", "Quản trị", null, true, true, T0, T0),
                new RoleResponse(UUID.randomUUID(), "SUPPORT", "Hỗ trợ", "Tùy chỉnh", false, false, T0, T0.plusSeconds(60))));
    }

    private String bearer(List<String> perms) {
        return "Bearer " + tokens.issue(UUID.randomUUID(), List.of("X"), perms).value();
    }

    private MvcResult call(HttpMethod method, String path, String authorization) throws Exception {
        MockHttpServletRequestBuilder request = withHeader(MockMvcRequestBuilders.request(method, path), "/api/v1/");
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mvc.perform(request).andReturn();
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private void assertError(MvcResult r, int status, ErrorCode code) throws Exception {
        assertThat(r.getResponse().getStatus()).isEqualTo(status);
        assertThat(r.getResponse().getHeader("Cache-Control")).contains("no-store");
        JsonNode b = body(r);
        assertThat(b.path("success").asBoolean()).isFalse();
        assertThat(b.has("data")).isFalse();
        assertThat(b.path("error").path("code").asText()).isEqualTo(code.getCode());
        assertThat(b.path("error").path("message").asText()).isEqualTo(code.getMessage());
    }

    /** XR-01, 13, 14, 15, 16: có role:read → 200, mảng đúng tám khóa mỗi phần tử, description null tường minh, UTC, no-store. */
    @Test
    void roleReadReturns200WithEightKeys() throws Exception {
        MvcResult r = call(HttpMethod.GET, ROLES, bearer(List.of("role:read")));

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(r.getResponse().getHeader("Cache-Control")).contains("no-store");
        JsonNode b = body(r);
        assertThat(b.path("success").asBoolean()).isTrue();
        assertThat(b.path("timestamp").asText()).endsWith("Z");
        assertThat(b.path("data").isArray()).isTrue();
        assertThat(b.path("data")).hasSize(2);
        for (JsonNode item : b.path("data")) {
            List<String> names = new ArrayList<>();
            item.fieldNames().forEachRemaining(names::add);
            assertThat(names).containsExactlyInAnyOrder("id", "code", "name", "description", "isSystem", "isAssignable",
                    "createdAt", "updatedAt");
        }
        JsonNode admin = b.path("data").get(0);
        assertThat(admin.path("description").isNull()).isTrue();
        assertThat(admin.path("isSystem").isBoolean()).isTrue();
        assertThat(admin.path("isSystem").asBoolean()).isTrue();
        assertThat(admin.path("createdAt").asText()).isEqualTo("2026-12-20T08:30:00Z");
        JsonNode support = b.path("data").get(1);
        assertThat(support.path("isSystem").asBoolean()).isFalse();
        assertThat(support.path("isAssignable").asBoolean()).isFalse();
        assertThat(support.path("updatedAt").asText()).isEqualTo("2026-12-20T08:31:00Z");
        assertThat(b.toString()).doesNotContain("permissions").doesNotContain("deletedAt").doesNotContain("version");
    }

    /** XR-17: thiếu X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID, trước cả 401. */
    @Test
    void missingClientMessageIdIs400BeforeAuth() throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.get(ROLES)).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(r).path("error").path("code").asText()).isEqualTo(ErrorCode.CLIENT_MESSAGE_ID_INVALID.getCode());
        verify(roleListService, never()).list();
    }

    /** XR-05, 06, 07: không token / lược đồ sai / token rác / sai loại → 401 đúng mã; service không được gọi. */
    @Test
    void tokenProblemsAre401() throws Exception {
        assertError(call(HttpMethod.GET, ROLES, null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(HttpMethod.GET, ROLES, "Basic abc"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(HttpMethod.GET, ROLES, "Bearer abc.def.ghi"), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        verify(roleListService, never()).list();
    }

    /** XR-02, 03, 04: không có role:read (kể cả role:manage, quyền người dùng, hay perms rỗng của STAFF/CUSTOMER) → 403 FORBIDDEN. */
    @Test
    void withoutRoleReadIs403() throws Exception {
        for (List<String> perms : List.of(List.<String>of(), List.of("role:manage"), List.of("user:read", "user:update"),
                List.of("product:read", "order:read", "order:update"), List.of("product:read", "order:create", "order:read_own"))) {
            assertError(call(HttpMethod.GET, ROLES, bearer(perms)), 403, ErrorCode.FORBIDDEN);
        }
        verify(roleListService, never()).list();
    }

    /** XR-19: query string (page, keyword, sort) bị bỏ qua, vẫn 200 như không tham số. */
    @Test
    void queryStringIsIgnored() throws Exception {
        MvcResult r = call(HttpMethod.GET, ROLES + "?page=1&keyword=x&sort=name&size=abc", bearer(List.of("role:read")));

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(r).path("data")).hasSize(2);
    }

    /** XR-20 (cập nhật ở 0044): method khác GET/POST → 401 không token, 403 thiếu quyền, 405 + Allow: GET, POST khi đủ quyền; service không được gọi. */
    @Test
    void wrongMethodsFollow401Then403Then405() throws Exception {
        for (HttpMethod method : List.of(HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE)) {
            assertError(call(method, ROLES, null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
            assertError(call(method, ROLES, bearer(List.of("role:manage"))), 403, ErrorCode.FORBIDDEN);
            MvcResult r = call(method, ROLES, bearer(List.of("role:read")));
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(java.util.Set.of(r.getResponse().getHeader("Allow").split(",\\s*"))).containsExactlyInAnyOrder("GET", "POST");
        }
        verify(roleListService, never()).list();
    }

    /** Đường dẫn nhiều tầng (/roles/x/y, /roles/{id}/x; /roles/{id} có từ 0045) không có route: không bao giờ chạm service, không 200/405. */
    @Test
    void deeperPathsAreDenied() throws Exception {
        String token = bearer(List.of("role:read", "role:manage"));
        for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PATCH, HttpMethod.DELETE)) {
            for (String path : new String[] {ROLES + "/" + UUID.randomUUID() + "/x", ROLES + "/x/y"}) {
                assertThat(call(method, path, token).getResponse().getStatus()).as(method + " " + path).isIn(401, 403, 404);
            }
        }
        verify(roleListService, never()).list();
    }
}
