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
import com.shopsphere.identity.dto.DeleteRoleResponse;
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
 * Bảo mật và hình dạng phản hồi của {@code DELETE /api/v1/roles/{id}} (ticket 0046, ADR 0032) với cấu hình bảo mật thật và controller
 * thật (service là mock): quyền {@code role:manage} từ claim {@code perms}; thứ tự 400 header → 401 → 403 → INVALID_UUID → body → service;
 * 405 {@code Allow: PATCH, DELETE} trên {@code /roles/{id}}; đoạn nhiều tầng bị chặn. Ánh xạ XRD-01, 04..07, 27, 28, 29.
 */
@WebMvcTest
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ClockConfig.class})
class RoleDeleteSecurityTest {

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

    private static final Instant T0 = Instant.parse("2027-01-02T01:30:00.123Z");
    private static final UUID ROLE_ID = UUID.fromString("770e8400-e29b-41d4-a716-446655440000");
    private static final String ROLE = "/api/v1/roles/" + ROLE_ID;
    private JwtTokenService tokens;

    @BeforeEach
    void setUp() {
        reset(roleDeleteService);
        tokens = new JwtTokenService(props, clock);
        when(roleDeleteService.delete(any(), any(), any())).thenReturn(DeleteRoleResponse.of(ROLE_ID, T0));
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
        verify(roleDeleteService, never()).delete(any(), any(), any());
    }

    /** XRD-01: có role:manage, không body → 200, no-store, data đúng ba khóa {id, deleted:true, deletedAt mili giây UTC}. */
    @Test
    void roleManageReturns200() throws Exception {
        MvcResult r = call(HttpMethod.DELETE, ROLE, bearer(List.of("role:manage")), null);

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(r.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(r.getResponse().getHeader("Location")).isNull();
        JsonNode b = body(r);
        assertThat(b.path("success").asBoolean()).isTrue();
        assertThat(b.path("timestamp").asText()).endsWith("Z");
        List<String> names = new java.util.ArrayList<>();
        b.path("data").fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactly("id", "deleted", "deletedAt");
        assertThat(b.path("data").path("id").asText()).isEqualTo(ROLE_ID.toString());
        assertThat(b.path("data").path("deleted").isBoolean()).isTrue();
        assertThat(b.path("data").path("deleted").asBoolean()).isTrue();
        assertThat(b.path("data").path("deletedAt").asText()).isEqualTo("2027-01-02T01:30:00.123Z");
        verify(roleDeleteService).delete(any(UUID.class), eq(ROLE_ID), any());
    }

    /** XRD-07: body rỗng (Content-Length: 0) hợp lệ. */
    @Test
    void emptyBodyIsAccepted() throws Exception {
        MockHttpServletRequestBuilder request = withHeader(MockMvcRequestBuilders.delete(ROLE), "/api/v1/")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("role:manage"))).contentType(MediaType.APPLICATION_JSON).content(new byte[0]);

        assertThat(mvc.perform(request).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    /** XRD-28: thiếu X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID, trước cả 401. */
    @Test
    void missingClientMessageIdIs400BeforeAuth() throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.delete(ROLE)).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(r).path("error").path("code").asText()).isEqualTo(ErrorCode.CLIENT_MESSAGE_ID_INVALID.getCode());
        verifyNoServiceCall();
    }

    /** XRD-05: không token / lược đồ sai / token rác → 401; service không được gọi. */
    @Test
    void tokenProblemsAre401() throws Exception {
        assertError(call(HttpMethod.DELETE, ROLE, null, null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(HttpMethod.DELETE, ROLE, "Basic abc", null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(HttpMethod.DELETE, ROLE, "Bearer abc.def.ghi", null), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        verifyNoServiceCall();
    }

    /** XRD-04: không có role:manage (kể cả chỉ role:read) → 403 FORBIDDEN, đến trước INVALID_UUID và kiểm body; service không được gọi. */
    @Test
    void withoutRoleManageIs403BeforeEverything() throws Exception {
        for (List<String> perms : List.of(List.<String>of(), List.of("role:read"), List.of("user:read", "user:update", "user:delete"),
                List.of("product:read", "order:read", "order:update"), List.of("product:read", "order:create", "order:read_own"))) {
            String t = bearer(perms);
            assertError(call(HttpMethod.DELETE, ROLE, t, null), 403, ErrorCode.FORBIDDEN);
            assertError(call(HttpMethod.DELETE, ROLE, t, "{}"), 403, ErrorCode.FORBIDDEN);
            assertError(call(HttpMethod.DELETE, "/api/v1/roles/abc", t, "x"), 403, ErrorCode.FORBIDDEN);
        }
        verifyNoServiceCall();
    }

    /** XRD-06: id không phải UUID chặt → 400 INVALID_UUID (thông điệp trung tính), trước cả body; service không được gọi. */
    @Test
    void badIdIs400BeforeBody() throws Exception {
        String token = bearer(List.of("role:manage"));
        for (String id : new String[] {"abc", "1-1-1-1-1", "770e8400-e29b-41d4-a716-44665544000", "770e8400-e29b-41d4-a716-44665544000g"}) {
            for (String body : new String[] {null, "{}", "x"}) {
                MvcResult r = call(HttpMethod.DELETE, "/api/v1/roles/" + id, token, body);
                assertError(r, 400, ErrorCode.INVALID_UUID);
                assertThat(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("người dùng").doesNotContain(id);
            }
        }
        verifyNoServiceCall();
    }

    /** XRD-07: có bất kỳ byte nào trong body ({@code {}}, đối tượng, chữ thường, khoảng trắng) → 400 INVALID_REQUEST; service không được gọi. */
    @Test
    void anyBodyIsInvalidRequest() throws Exception {
        String token = bearer(List.of("role:manage"));
        for (String body : new String[] {"{}", "{\"a\":1}", "x", " ", "[]", "null", "{\"name\":\"x\"}"}) {
            assertError(call(HttpMethod.DELETE, ROLE, token, body), 400, ErrorCode.INVALID_REQUEST);
        }
        verifyNoServiceCall();
    }

    /** XRD-08..11, 22: 404/403/409 của service đi qua đúng envelope. */
    @Test
    void serviceErrorsMapToEnvelope() throws Exception {
        String token = bearer(List.of("role:manage"));
        int[] statuses = {404, 403, 409, 409};
        ErrorCode[] codes = {ErrorCode.ROLE_NOT_FOUND, ErrorCode.SYSTEM_ROLE_DELETION_NOT_ALLOWED, ErrorCode.ROLE_IN_USE, ErrorCode.ROLE_DELETE_CONFLICT};
        for (int i = 0; i < codes.length; i++) {
            doThrow(new ApiException(codes[i])).when(roleDeleteService).delete(any(), any(), any());
            assertError(call(HttpMethod.DELETE, ROLE, token, null), statuses[i], codes[i]);
        }
    }

    /** XRD-27: method khác trên /roles/{id}: 401 không token, 403 thiếu role:read, 405 + Allow: PATCH, DELETE khi đủ quyền; không chạm service. */
    @Test
    void otherMethodsOnRoleAre405WithAllowPatchDelete() throws Exception {
        for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PUT)) {
            assertError(call(method, ROLE, null, "{}"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
            assertError(call(method, ROLE, bearer(List.of("role:manage")), "{}"), 403, ErrorCode.FORBIDDEN);
            MvcResult r = call(method, ROLE, bearer(List.of("role:read")), "{}");
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(Set.of(r.getResponse().getHeader("Allow").split(",\\s*"))).containsExactlyInAnyOrder("PATCH", "DELETE");
        }
        verifyNoServiceCall();
    }

    /** XRD-27: DELETE /roles (không id) → 405 Allow: GET, POST; đoạn nhiều tầng bị chặn với mọi method. */
    @Test
    void rolesCollectionAndDeeperPathsKeepTheirRules() throws Exception {
        assertError(call(HttpMethod.DELETE, "/api/v1/roles", null, null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(HttpMethod.DELETE, "/api/v1/roles", bearer(List.of("role:manage")), null), 403, ErrorCode.FORBIDDEN);
        MvcResult r = call(HttpMethod.DELETE, "/api/v1/roles", bearer(List.of("role:read")), null);
        assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
        assertThat(Set.of(r.getResponse().getHeader("Allow").split(",\\s*"))).containsExactlyInAnyOrder("GET", "POST");
        String token = bearer(List.of("role:read", "role:manage"));
        for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PATCH, HttpMethod.DELETE)) {
            for (String path : new String[] {ROLE + "/x", ROLE + "/restore", "/api/v1/roles/x/y"}) {
                assertThat(call(method, path, token, null).getResponse().getStatus()).as(method + " " + path).isIn(401, 403, 404);
            }
        }
        verifyNoServiceCall();
    }
}
