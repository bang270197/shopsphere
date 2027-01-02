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
import com.shopsphere.identity.dto.CreateRoleRequest;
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
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Bảo mật và hình dạng phản hồi của {@code POST /api/v1/roles} (ticket 0044, ADR 0030) với cấu hình bảo mật thật và controller thật
 * (service là mock): quyền {@code role:manage} đọc từ claim {@code perms}; thứ tự 400 {@code CLIENT_MESSAGE_ID_INVALID} → 401 → 403
 * → body → 201/409; {@code Location}, {@code no-store}; 405 {@code Allow: GET, POST}; {@code /roles/{id}} vẫn bị chặn; {@code GET}
 * vẫn cần {@code role:read}. Ánh xạ XC-01..07, 18, 19, 27, 29, 30, 33.
 */
@WebMvcTest
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ClockConfig.class})
class RoleCreateSecurityTest {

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

    private static final Instant T0 = Instant.parse("2026-12-31T01:30:00Z");
    private static final String ROLES = "/api/v1/roles";
    private static final String BODY = "{\"code\":\"order_manager\",\"name\":\" Order Manager \",\"description\":\"Mô tả\"}";
    private static final UUID ROLE_ID = UUID.fromString("770e8400-e29b-41d4-a716-446655440000");
    private JwtTokenService tokens;

    @BeforeEach
    void setUp() {
        reset(roleCreateService, roleListService);
        tokens = new JwtTokenService(props, clock);
        when(roleCreateService.create(any(), any(), any())).thenReturn(
                new RoleResponse(ROLE_ID, "ORDER_MANAGER", "Order Manager", "Mô tả", false, true, T0, T0));
    }

    private String bearer(List<String> perms) {
        return "Bearer " + tokens.issue(UUID.randomUUID(), List.of("X"), perms).value();
    }

    private MvcResult call(HttpMethod method, String path, String authorization, String body) throws Exception {
        MockHttpServletRequestBuilder request = withHeader(MockMvcRequestBuilders.request(method, path), "/api/v1/");
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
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

    /** XC-01, 26: có role:manage → 201, Location, no-store, đúng 8 khóa, service nhận body đã chuẩn hóa. */
    @Test
    void roleManageReturns201WithLocation() throws Exception {
        MvcResult r = call(HttpMethod.POST, ROLES, bearer(List.of("role:manage")), BODY);

        assertThat(r.getResponse().getStatus()).isEqualTo(201);
        assertThat(r.getResponse().getHeader("Location")).isEqualTo("/api/v1/roles/" + ROLE_ID);
        assertThat(r.getResponse().getHeader("Cache-Control")).contains("no-store");
        JsonNode b = body(r);
        assertThat(b.path("success").asBoolean()).isTrue();
        assertThat(b.path("timestamp").asText()).endsWith("Z");
        List<String> names = new java.util.ArrayList<>();
        b.path("data").fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("id", "code", "name", "description", "isSystem", "isAssignable",
                "createdAt", "updatedAt");
        assertThat(b.path("data").path("isSystem").asBoolean()).isFalse();
        assertThat(b.path("data").path("isAssignable").asBoolean()).isTrue();
        assertThat(b.path("data").path("createdAt").asText()).isEqualTo("2026-12-31T01:30:00Z");
        verify(roleCreateService).create(any(UUID.class), eq(new CreateRoleRequest("ORDER_MANAGER", "Order Manager", "Mô tả")), any());
    }

    /** XC-27: thiếu X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID, trước cả 401. */
    @Test
    void missingClientMessageIdIs400BeforeAuth() throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.post(ROLES).contentType(MediaType.APPLICATION_JSON).content(BODY)).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(r).path("error").path("code").asText()).isEqualTo(ErrorCode.CLIENT_MESSAGE_ID_INVALID.getCode());
        verify(roleCreateService, never()).create(any(), any(), any());
    }

    /** XC-05, 06: không token / lược đồ sai / token rác → 401 đúng mã; service không được gọi. */
    @Test
    void tokenProblemsAre401() throws Exception {
        assertError(call(HttpMethod.POST, ROLES, null, BODY), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(HttpMethod.POST, ROLES, "Basic abc", BODY), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(HttpMethod.POST, ROLES, "Bearer abc.def.ghi", BODY), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        verify(roleCreateService, never()).create(any(), any(), any());
    }

    /** XC-02, 03, 04: không có role:manage (kể cả role:read, STAFF, CUSTOMER, perms rỗng) → 403 FORBIDDEN, kể cả khi body sai; service không được gọi. */
    @Test
    void withoutRoleManageIs403EvenWithBadBody() throws Exception {
        for (List<String> perms : List.of(List.<String>of(), List.of("role:read"), List.of("user:read", "user:update", "user:delete"),
                List.of("product:read", "order:read", "order:update"), List.of("product:read", "order:create", "order:read_own"))) {
            assertError(call(HttpMethod.POST, ROLES, bearer(perms), BODY), 403, ErrorCode.FORBIDDEN);
            assertError(call(HttpMethod.POST, ROLES, bearer(perms), "{bad"), 403, ErrorCode.FORBIDDEN);
        }
        verify(roleCreateService, never()).create(any(), any(), any());
    }

    /** XC-07, 08, 18, 19, 34: body sai → 400 đúng mã sau khi qua 401/403; service không được gọi. */
    @Test
    void badBodiesAre400() throws Exception {
        String token = bearer(List.of("role:manage"));
        assertError(call(HttpMethod.POST, ROLES, token, "{bad"), 400, ErrorCode.INVALID_REQUEST);
        assertError(call(HttpMethod.POST, ROLES, token, "[]"), 400, ErrorCode.INVALID_REQUEST);
        assertError(call(HttpMethod.POST, ROLES, token, "{}"), 400, ErrorCode.VALIDATION_ERROR);
        assertError(call(HttpMethod.POST, ROLES, token, "{\"code\":123,\"name\":[\"x\"]}"), 400, ErrorCode.VALIDATION_ERROR);
        assertError(call(HttpMethod.POST, ROLES, token, "{\"code\":\"ROLE_A1\",\"name\":\"n\",\"isSystem\":true}"), 400,
                ErrorCode.UNSUPPORTED_FIELD);
        assertError(call(HttpMethod.POST, ROLES, token, "{\"code\":\"ROLE_A1\",\"name\":\"n\",\"permissions\":[\"x\"]}"), 400,
                ErrorCode.UNSUPPORTED_FIELD);
        verify(roleCreateService, never()).create(any(), any(), any());
    }

    /** XC-07: không gửi body (có Content-Type JSON) → INVALID_REQUEST. */
    @Test
    void noBodyIsInvalidRequest() throws Exception {
        MockHttpServletRequestBuilder request = withHeader(MockMvcRequestBuilders.post(ROLES), "/api/v1/")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("role:manage"))).contentType(MediaType.APPLICATION_JSON);

        assertError(mvc.perform(request).andReturn(), 400, ErrorCode.INVALID_REQUEST);
    }

    /** XC-30: Content-Type không phải JSON → 415, không gọi service. */
    @Test
    void nonJsonContentTypeIs415() throws Exception {
        MockHttpServletRequestBuilder request = withHeader(MockMvcRequestBuilders.post(ROLES), "/api/v1/")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("role:manage"))).contentType(MediaType.TEXT_PLAIN).content(BODY);

        assertError(mvc.perform(request).andReturn(), 415, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
        verify(roleCreateService, never()).create(any(), any(), any());
    }

    /** XC-15..17: service ném 409 → 409 ROLE_CODE_ALREADY_EXISTS đúng envelope, không echo code. */
    @Test
    void duplicateCodeIs409() throws Exception {
        doThrow(new ApiException(ErrorCode.ROLE_CODE_ALREADY_EXISTS)).when(roleCreateService).create(any(), any(), any());

        MvcResult r = call(HttpMethod.POST, ROLES, bearer(List.of("role:manage")), BODY);

        assertError(r, 409, ErrorCode.ROLE_CODE_ALREADY_EXISTS);
        assertThat(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("ORDER_MANAGER");
    }

    /** XC-24: service ném 503 → 503 đúng envelope. */
    @Test
    void serviceUnavailableIs503() throws Exception {
        doThrow(new ApiException(ErrorCode.SERVICE_UNAVAILABLE)).when(roleCreateService).create(any(), any(), any());

        assertError(call(HttpMethod.POST, ROLES, bearer(List.of("role:manage")), BODY), 503, ErrorCode.SERVICE_UNAVAILABLE);
    }

    /** XC-29: PUT/PATCH/DELETE → 401 không token, 403 thiếu role:read, 405 + Allow {GET, POST} khi đủ quyền; service không được gọi. */
    @Test
    void otherMethodsFollow401Then403Then405() throws Exception {
        for (HttpMethod method : List.of(HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE)) {
            assertError(call(method, ROLES, null, null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
            assertError(call(method, ROLES, bearer(List.of("user:read")), null), 403, ErrorCode.FORBIDDEN);
            MvcResult r = call(method, ROLES, bearer(List.of("role:read", "role:manage")), null);
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(Set.of(r.getResponse().getHeader("Allow").split(",\\s*"))).containsExactlyInAnyOrder("GET", "POST");
        }
        verify(roleCreateService, never()).create(any(), any(), any());
    }

    /** XC-33: GET vẫn cần role:read (role:manage một mình bị 403), có role:read thì 200. */
    @Test
    void getStillRequiresRoleRead() throws Exception {
        when(roleListService.list()).thenReturn(List.of());

        assertError(call(HttpMethod.GET, ROLES, bearer(List.of("role:manage")), null), 403, ErrorCode.FORBIDDEN);
        assertThat(call(HttpMethod.GET, ROLES, bearer(List.of("role:read")), null).getResponse().getStatus()).isEqualTo(200);
    }

    /** XC-33 (cập nhật ở 0045): đoạn nhiều tầng /roles/{id}/x (mọi method) vẫn bị chặn, không chạm service. */
    @Test
    void deeperPathsAreStillDenied() throws Exception {
        String token = bearer(List.of("role:read", "role:manage"));
        for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PATCH, HttpMethod.DELETE)) {
            assertThat(call(method, ROLES + "/" + ROLE_ID + "/x", token, null).getResponse().getStatus()).as(method.name()).isIn(401, 403, 404);
        }
        verify(roleCreateService, never()).create(any(), any(), any());
    }
}
