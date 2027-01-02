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
import com.shopsphere.identity.dto.UpdateRoleRequest;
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
 * Bảo mật và hình dạng phản hồi của {@code PATCH /api/v1/roles/{id}} (ticket 0045, ADR 0031) với cấu hình bảo mật thật và controller
 * thật (service là mock): quyền {@code role:manage} từ claim {@code perms}; thứ tự 400 header → 401 → 403 → INVALID_UUID → body →
 * 404/403 system → 200/409; 405 {@code Allow: PATCH} trên {@code /roles/{id}}; đoạn nhiều tầng bị chặn. Ánh xạ XRU-03..05, 08, 09, 22, 23, 24.
 */
@WebMvcTest
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ClockConfig.class})
class RoleUpdateSecurityTest {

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
    private static final UUID ROLE_ID = UUID.fromString("770e8400-e29b-41d4-a716-446655440000");
    private static final String ROLE = "/api/v1/roles/" + ROLE_ID;
    private static final String BODY = "{\"name\":\" Order Supervisor \",\"description\":null,\"isAssignable\":false}";
    private JwtTokenService tokens;

    @BeforeEach
    void setUp() {
        reset(roleUpdateService);
        tokens = new JwtTokenService(props, clock);
        when(roleUpdateService.update(any(), any(), any(), any())).thenReturn(
                new RoleResponse(ROLE_ID, "ORDER_MANAGER", "Order Supervisor", null, false, false, T0, T0));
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

    private void verifyNoServiceCall() {
        verify(roleUpdateService, never()).requireUpdatable(any());
        verify(roleUpdateService, never()).update(any(), any(), any(), any());
    }

    /** XRU-01: có role:manage → 200, no-store, đúng 8 khóa; service nhận request đã chuẩn hóa (presence-aware). */
    @Test
    void roleManageReturns200() throws Exception {
        MvcResult r = call(HttpMethod.PATCH, ROLE, bearer(List.of("role:manage")), BODY);

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(r.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(r.getResponse().getHeader("Location")).isNull();
        JsonNode b = body(r);
        assertThat(b.path("success").asBoolean()).isTrue();
        List<String> names = new java.util.ArrayList<>();
        b.path("data").fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("id", "code", "name", "description", "isSystem", "isAssignable", "createdAt", "updatedAt");
        verify(roleUpdateService).requireUpdatable(ROLE_ID);
        verify(roleUpdateService).update(any(UUID.class), eq(ROLE_ID), eq(new UpdateRoleRequest("Order Supervisor", true, null, false)), any());
    }

    /** XRU-23: thiếu X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID, trước cả 401. */
    @Test
    void missingClientMessageIdIs400BeforeAuth() throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.patch(ROLE).contentType(MediaType.APPLICATION_JSON).content(BODY)).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(r).path("error").path("code").asText()).isEqualTo(ErrorCode.CLIENT_MESSAGE_ID_INVALID.getCode());
        verifyNoServiceCall();
    }

    /** XRU-04: không token / lược đồ sai / token rác → 401; service không được gọi. */
    @Test
    void tokenProblemsAre401() throws Exception {
        assertError(call(HttpMethod.PATCH, ROLE, null, BODY), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(HttpMethod.PATCH, ROLE, "Basic abc", BODY), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(HttpMethod.PATCH, ROLE, "Bearer abc.def.ghi", BODY), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        verifyNoServiceCall();
    }

    /** XRU-03: không có role:manage → 403 FORBIDDEN, đến trước INVALID_UUID và kiểm body; service không được gọi. */
    @Test
    void withoutRoleManageIs403BeforeEverything() throws Exception {
        for (List<String> perms : List.of(List.<String>of(), List.of("role:read"), List.of("user:read", "user:update", "user:delete"),
                List.of("product:read", "order:read", "order:update"), List.of("product:read", "order:create", "order:read_own"))) {
            String t = bearer(perms);
            assertError(call(HttpMethod.PATCH, ROLE, t, BODY), 403, ErrorCode.FORBIDDEN);
            assertError(call(HttpMethod.PATCH, ROLE, t, "{bad"), 403, ErrorCode.FORBIDDEN);
            assertError(call(HttpMethod.PATCH, "/api/v1/roles/abc", t, "{bad"), 403, ErrorCode.FORBIDDEN);
        }
        verifyNoServiceCall();
    }

    /** XRU-05: id không phải UUID chặt → 400 INVALID_UUID (thông điệp trung tính), trước cả body sai; service không được gọi. */
    @Test
    void badIdIs400BeforeBody() throws Exception {
        String token = bearer(List.of("role:manage"));
        for (String id : new String[] {"abc", "1-1-1-1-1", "770e8400-e29b-41d4-a716-44665544000", "770e8400-e29b-41d4-a716-44665544000g"}) {
            MvcResult r = call(HttpMethod.PATCH, "/api/v1/roles/" + id, token, "{bad");
            assertError(r, 400, ErrorCode.INVALID_UUID);
            assertThat(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("người dùng").doesNotContain(id);
        }
        verifyNoServiceCall();
    }

    /** XRU-08, 09: body sai → 400 đúng mã (sau khi qua 401/403/UUID); service không được gọi, kể cả khi vai trò không tồn tại (400 đến trước 404). */
    @Test
    void badBodiesAre400() throws Exception {
        String token = bearer(List.of("role:manage"));
        assertError(call(HttpMethod.PATCH, ROLE, token, "{bad"), 400, ErrorCode.INVALID_REQUEST);
        assertError(call(HttpMethod.PATCH, ROLE, token, "[]"), 400, ErrorCode.INVALID_REQUEST);
        assertError(call(HttpMethod.PATCH, ROLE, token, "{}"), 400, ErrorCode.INVALID_REQUEST);
        assertError(call(HttpMethod.PATCH, ROLE, token, "{\"name\":\"a\",\"name\":\"b\"}"), 400, ErrorCode.INVALID_REQUEST);
        assertError(call(HttpMethod.PATCH, ROLE, token, "{\"name\":null}"), 400, ErrorCode.VALIDATION_ERROR);
        assertError(call(HttpMethod.PATCH, ROLE, token, "{\"isAssignable\":\"true\"}"), 400, ErrorCode.VALIDATION_ERROR);
        assertError(call(HttpMethod.PATCH, ROLE, token, "{\"code\":\"X\"}"), 400, ErrorCode.UNSUPPORTED_FIELD);
        assertError(call(HttpMethod.PATCH, ROLE, token, "{\"name\":\"\",\"isSystem\":true}"), 400, ErrorCode.UNSUPPORTED_FIELD);
        verifyNoServiceCall();
    }

    /** XRU-08: không gửi body (có Content-Type JSON) → INVALID_REQUEST. */
    @Test
    void noBodyIsInvalidRequest() throws Exception {
        MockHttpServletRequestBuilder request = withHeader(MockMvcRequestBuilders.patch(ROLE), "/api/v1/")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("role:manage"))).contentType(MediaType.APPLICATION_JSON);

        assertError(mvc.perform(request).andReturn(), 400, ErrorCode.INVALID_REQUEST);
        verifyNoServiceCall();
    }

    /** XRU-06, 07: 404/403 của service đi qua đúng envelope; update không được gọi khi requireUpdatable ném lỗi. */
    @Test
    void notFoundAndSystemRoleMapToEnvelope() throws Exception {
        String token = bearer(List.of("role:manage"));
        doThrow(new ApiException(ErrorCode.ROLE_NOT_FOUND)).when(roleUpdateService).requireUpdatable(ROLE_ID);
        assertError(call(HttpMethod.PATCH, ROLE, token, BODY), 404, ErrorCode.ROLE_NOT_FOUND);
        doThrow(new ApiException(ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED)).when(roleUpdateService).requireUpdatable(ROLE_ID);
        assertError(call(HttpMethod.PATCH, ROLE, token, BODY), 403, ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED);
        verify(roleUpdateService, never()).update(any(), any(), any(), any());
    }

    /** XRU-19: 409 ROLE_UPDATE_CONFLICT từ service đi qua đúng envelope. */
    @Test
    void conflictMapsToEnvelope() throws Exception {
        doThrow(new ApiException(ErrorCode.ROLE_UPDATE_CONFLICT)).when(roleUpdateService).update(any(), any(), any(), any());

        assertError(call(HttpMethod.PATCH, ROLE, bearer(List.of("role:manage")), BODY), 409, ErrorCode.ROLE_UPDATE_CONFLICT);
    }

    /** XRU-22: method khác trên /roles/{id}: 401 không token, 403 thiếu role:read, 405 + Allow: PATCH, DELETE khi đủ quyền (DELETE đã có handler từ ticket 0046); không chạm service. */
    @Test
    void otherMethodsOnRoleAre405WithAllowPatch() throws Exception {
        for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PUT)) {
            assertError(call(method, ROLE, null, "{}"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
            assertError(call(method, ROLE, bearer(List.of("role:manage")), "{}"), 403, ErrorCode.FORBIDDEN);
            MvcResult r = call(method, ROLE, bearer(List.of("role:read")), "{}");
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(Set.of(r.getResponse().getHeader("Allow").split(",\\s*"))).containsExactlyInAnyOrder("PATCH", "DELETE");
        }
        verifyNoServiceCall();
    }

    /** XRU-22: PATCH /roles (không id) vẫn 405 Allow: GET, POST; đoạn nhiều tầng /roles/{id}/x và /roles/x/y bị chặn với mọi method. */
    @Test
    void rolesCollectionAndDeeperPathsKeepTheirRules() throws Exception {
        MvcResult r = call(HttpMethod.PATCH, "/api/v1/roles", bearer(List.of("role:read")), "{}");
        assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
        assertThat(Set.of(r.getResponse().getHeader("Allow").split(",\\s*"))).containsExactlyInAnyOrder("GET", "POST");
        String token = bearer(List.of("role:read", "role:manage"));
        for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PATCH, HttpMethod.DELETE)) {
            for (String path : new String[] {ROLE + "/x", "/api/v1/roles/x/y"}) {
                assertThat(call(method, path, token, "{}").getResponse().getStatus()).as(method + " " + path).isIn(401, 403, 404);
            }
        }
        verifyNoServiceCall();
    }
}
