package com.shopsphere.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static com.shopsphere.support.TestClientMessageId.get;
import static com.shopsphere.support.TestClientMessageId.withHeader;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.api.ApiResponseFactory;
import com.shopsphere.common.api.PagedResponse;
import com.shopsphere.common.api.Pagination;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.config.ClockConfig;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.UserListItemResponse;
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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Hồi quy bảo mật của {@code GET /api/v1/users} (ticket 0038, ADR 0024 điểm 1) với cấu hình bảo mật thật: quyền
 * {@code user:read} đọc từ claim {@code perms}, 401 trước 403, 403 dạng bao và không gọi service, các method khác vẫn bị
 * từ chối, các endpoint cũ không bị đổi. Ánh xạ UL-02..05.
 */
@WebMvcTest
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ClockConfig.class})
class UserListSecurityTest {

    @MockitoBean AuthRegistrationService registrationService;
    @MockitoBean AuthLoginService loginService;
    @MockitoBean AuthLogoutService logoutService;
    @MockitoBean AuthCurrentUserService currentUserService;
    @MockitoBean AuthChangePasswordService changePasswordService;
    @MockitoBean CaptchaService captchaService;
    @MockitoBean UserListService userListService;
    @MockitoBean RoleListService roleListService;
    @MockitoBean RoleCreateService roleCreateService;
    @MockitoBean RoleUpdateService roleUpdateService;
    @MockitoBean RoleDeleteService roleDeleteService;
    @MockitoBean UserDetailService userDetailService;
    @MockitoBean UserUpdateService userUpdateService;
    @MockitoBean UserDeleteService userDeleteService;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AppProperties props;
    @Autowired Clock clock;

    private JwtTokenService tokens;

    /** Dựng bộ phát token cùng cấu hình và đồng hồ với ứng dụng, đặt lại mock. */
    @BeforeEach
    void setUp() {
        reset(userListService);
        tokens = new JwtTokenService(props, clock);
        when(userListService.list(any())).thenReturn(PagedResponse.<UserListItemResponse>of(List.of(),
                Pagination.of(0, 20, 0)));
    }

    private String token(List<String> perms) {
        return tokens.issue(UUID.randomUUID(), List.of("X"), perms).value();
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** UL-02: không có Authorization → 401 MISSING_ACCESS_TOKEN, service không được gọi. */
    @Test
    void missingTokenIs401() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/users")).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(401);
        assertThat(body(r).path("error").path("code").asText()).isEqualTo("MISSING_ACCESS_TOKEN");
        verify(userListService, never()).list(any());
    }

    /** UL-03: token rác → 401 INVALID_ACCESS_TOKEN. */
    @Test
    void garbageTokenIs401() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, "Bearer abc.def.ghi")).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(401);
        assertThat(body(r).path("error").path("code").asText()).isEqualTo("INVALID_ACCESS_TOKEN");
    }

    /** UL-05: token hợp lệ nhưng không có user:read (kể cả perms rỗng hay quyền khác) → 403 FORBIDDEN dạng bao, không gọi service. */
    @Test
    void tokenWithoutUserReadIs403Envelope() throws Exception {
        for (List<String> perms : List.of(List.<String>of(), List.of("product:read", "role:manage"), List.of("USER:READ"),
                List.of("user:read "))) {
            MvcResult r = mvc.perform(get("/api/v1/users")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(perms))).andReturn();

            assertThat(r.getResponse().getStatus()).as(perms.toString()).isEqualTo(403);
            JsonNode b = body(r);
            assertThat(b.path("success").asBoolean()).isFalse();
            assertThat(b.path("error").path("code").asText()).isEqualTo("FORBIDDEN");
            assertThat(b.path("error").path("message").asText()).isEqualTo(ErrorCode.FORBIDDEN.getMessage());
            assertThat(b.has("data")).isFalse();
        }
        verify(userListService, never()).list(any());
    }

    /** 403 đến trước 400: người không đủ quyền gửi tham số sai vẫn nhận 403 (không lộ gì về tham số). */
    @Test
    void forbiddenComesBeforeValidation() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/users?page=-1&size=abc")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(List.of()))).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(403);
    }

    /** UL-01: token có user:read → vào được controller và service được gọi. */
    @Test
    void tokenWithUserReadPasses() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(List.of("user:read")))).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(r.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(body(r).path("data").path("pagination").path("size").asInt()).isEqualTo(20);
        verify(userListService).list(any());
    }

    /** UD-35: có user:read + method sai trên /users → 405 METHOD_NOT_ALLOWED dạng bao, Allow: GET, no-store; thiếu quyền → 403; không token → 401. */
    @Test
    void wrongMethodsFollow401Then403Then405() throws Exception {
        String ok = "Bearer " + token(List.of("user:read"));
        String noPerm = "Bearer " + token(List.of("product:read"));
        for (var method : new org.springframework.http.HttpMethod[] {org.springframework.http.HttpMethod.POST,
                org.springframework.http.HttpMethod.PUT, org.springframework.http.HttpMethod.PATCH,
                org.springframework.http.HttpMethod.DELETE}) {
            var allowed = mvc.perform(withHeader(MockMvcRequestBuilders.request(method, "/api/v1/users"), "/api/v1/")
                    .header(HttpHeaders.AUTHORIZATION, ok)).andReturn().getResponse();
            assertThat(allowed.getStatus()).as(method.name()).isEqualTo(405);
            assertThat(allowed.getHeader("Allow")).isEqualTo("GET");
            assertThat(allowed.getHeader("Cache-Control")).contains("no-store");
            assertThat(allowed.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                    .contains("\"METHOD_NOT_ALLOWED\"");
            var forbidden = mvc.perform(withHeader(MockMvcRequestBuilders.request(method, "/api/v1/users"), "/api/v1/")
                    .header(HttpHeaders.AUTHORIZATION, noPerm)).andReturn().getResponse();
            assertThat(forbidden.getStatus()).as(method.name()).isEqualTo(403);
            assertThat(forbidden.getHeader("Allow")).isNull();
            var anonymous = mvc.perform(withHeader(MockMvcRequestBuilders.request(method, "/api/v1/users"), "/api/v1/"))
                    .andReturn().getResponse();
            assertThat(anonymous.getStatus()).as(method.name()).isEqualTo(401);
            assertThat(anonymous.getHeader("Allow")).isNull();
        }
        // Đường dẫn sâu hơn vẫn bị chặn như cũ (GET /users/{id} đã mở ở 0039; /roles thì không).
        assertThat(mvc.perform(get("/api/v1/users/" + UUID.randomUUID() + "/roles")
                .header(HttpHeaders.AUTHORIZATION, ok)).andReturn().getResponse().getStatus()).isIn(401, 403);
        verify(userListService, never()).list(any());
    }

    /** Hồi quy: token có user:read không mở thêm /auth/me cho người gọi sai (me vẫn cần Bearer riêng, thiếu → 401). */
    @Test
    void existingBearerEndpointsStillRequireToken() throws Exception {
        assertThat(mvc.perform(get("/api/v1/auth/me")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }
}
