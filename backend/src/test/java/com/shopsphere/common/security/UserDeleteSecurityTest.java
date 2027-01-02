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
import com.shopsphere.identity.dto.UserDeleteResponse;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Bảo mật và đầu vào của {@code DELETE /api/v1/users/{id}} (ticket 0042, ADR 0028) với cấu hình bảo mật thật và controller
 * thật (service là mock): thứ tự 401 → 403 → 400 {@code INVALID_UUID} → 404 → 403 tự xóa; quyền {@code user:delete} đọc từ
 * claim {@code perms}, độc lập với {@code user:read}/{@code user:update}; body bị bỏ qua; {@code no-store}; người gọi lấy từ
 * {@code sub}. Ánh xạ XD-01, 05, 17..21, 30..33.
 */
@WebMvcTest
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ClockConfig.class})
class UserDeleteSecurityTest {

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

    private final UUID target = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");
    private final Instant deletedAt = Instant.parse("2026-12-29T02:30:00Z");
    private JwtTokenService tokens;

    @BeforeEach
    void setUp() {
        reset(userDeleteService, userDetailService, userUpdateService);
        tokens = new JwtTokenService(props, clock);
        when(userDeleteService.delete(any(), any(), any())).thenReturn(UserDeleteResponse.of(target, deletedAt, 2));
    }

    private String bearer(List<String> perms) {
        return "Bearer " + tokens.issue(UUID.randomUUID(), List.of("X"), perms).value();
    }

    private MvcResult delete(String id, String authorization, String body) throws Exception {
        MockHttpServletRequestBuilder request = withHeader(MockMvcRequestBuilders.delete("/api/v1/users/{id}", id), "/api/v1/");
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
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

    private static Set<String> allow(MvcResult r) {
        return Arrays.stream(r.getResponse().getHeader("Allow").split("\\s*,\\s*")).collect(Collectors.toSet());
    }

    /** XD-01, XD-31: có user:delete → 200 bao thành công, no-store, đúng bốn khóa; service nhận đúng người gọi (sub) và id đích. */
    @Test
    void userDeleteReturns200WithFourKeys() throws Exception {
        UUID actor = UUID.randomUUID();
        String token = "Bearer " + tokens.issue(actor, List.of("ADMIN"), List.of("user:delete")).value();

        MvcResult r = delete(target.toString(), token, null);

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(r.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(body(r).path("success").asBoolean()).isTrue();
        List<String> names = new ArrayList<>();
        body(r).path("data").fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("id", "deleted", "deletedAt", "revokedSessions");
        assertThat(body(r).path("data").path("id").asText()).isEqualTo(target.toString());
        assertThat(body(r).path("data").path("deleted").asBoolean()).isTrue();
        assertThat(body(r).path("data").path("deletedAt").asText()).isEqualTo("2026-12-29T02:30:00Z");
        assertThat(body(r).path("data").path("revokedSessions").asInt()).isEqualTo(2);
        assertThat(body(r).path("timestamp").asText()).endsWith("Z");
        verify(userDeleteService).requireDeletable(eq(actor), eq(target));
        verify(userDeleteService).delete(eq(actor), eq(target), any());
    }

    /** XD-17: không token / lược đồ sai / token rác → 401 đúng mã; service không được gọi. */
    @Test
    void tokenProblemsAre401() throws Exception {
        assertError(delete(target.toString(), null, null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(delete(target.toString(), "Basic abc", null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(delete(target.toString(), "Bearer abc.def.ghi", null), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        assertError(delete("abc", null, null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        verify(userDeleteService, never()).delete(any(), any(), any());
    }

    /** XD-18: thiếu user:delete (không quyền, chỉ read/update, quyền khác) → 403 FORBIDDEN kể cả id lạ hay sai dạng; user:delete độc lập với user:read. */
    @Test
    void withoutUserDeleteIs403BeforeAnyIdCheck() throws Exception {
        for (List<String> perms : List.of(List.<String>of(), List.of("user:read"), List.of("user:update"),
                List.of("user:read", "user:update", "role:manage"))) {
            assertError(delete(target.toString(), bearer(perms), null), 403, ErrorCode.FORBIDDEN);
            assertError(delete(UUID.randomUUID().toString(), bearer(perms), null), 403, ErrorCode.FORBIDDEN);
            assertError(delete("abc", bearer(perms), null), 403, ErrorCode.FORBIDDEN);
        }
        verify(userDeleteService, never()).requireDeletable(any(), any());
        verify(userDeleteService, never()).delete(any(), any(), any());
    }

    /** Chỉ có user:delete (không user:read) vẫn DELETE được; nhưng không thay được user:read cho GET. */
    @Test
    void userDeleteAloneIsEnoughForDeleteButNotForGet() throws Exception {
        assertThat(delete(target.toString(), bearer(List.of("user:delete")), null).getResponse().getStatus()).isEqualTo(200);

        MvcResult get = mvc.perform(withHeader(MockMvcRequestBuilders.get("/api/v1/users/{id}", target), "/api/v1/")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:delete")))).andReturn();
        assertError(get, 403, ErrorCode.FORBIDDEN);
        MvcResult patch = mvc.perform(withHeader(MockMvcRequestBuilders.patch("/api/v1/users/{id}", target), "/api/v1/")
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"LOCKED\"}")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:delete")))).andReturn();
        assertError(patch, 403, ErrorCode.FORBIDDEN);
    }

    /** XD-19: có quyền + id sai định dạng → 400 INVALID_UUID, không echo giá trị, service không được gọi. */
    @Test
    void malformedIdIs400() throws Exception {
        String ok = bearer(List.of("user:delete"));

        MvcResult r = delete("marker-secret-id", ok, null);

        assertError(r, 400, ErrorCode.INVALID_UUID);
        assertThat(r.getResponse().getContentAsString()).doesNotContain("marker-secret-id");
        assertError(delete("550e8400-e29b-41d4-a716-44665544000", ok, null), 400, ErrorCode.INVALID_UUID);
        verify(userDeleteService, never()).requireDeletable(any(), any());
        verify(userDeleteService, never()).delete(any(), any(), any());
    }

    /** XD-20, XD-05, XD-21: 404 và tự xóa (403) lấy từ kiểm tra trước; lỗi nghiệp vụ của service ra đúng status và mã dạng bao, no-store. */
    @Test
    void serviceErrorsAreEnveloped() throws Exception {
        String ok = bearer(List.of("user:delete"));
        for (ErrorCode code : new ErrorCode[] {ErrorCode.USER_NOT_FOUND, ErrorCode.SELF_DELETE_NOT_ALLOWED}) {
            doThrow(new ApiException(code)).when(userDeleteService).requireDeletable(any(), eq(target));
            assertError(delete(target.toString(), ok, null), code.getHttpStatus().value(), code);
        }
        reset(userDeleteService);
        for (ErrorCode code : new ErrorCode[] {ErrorCode.USER_NOT_FOUND, ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED,
                ErrorCode.SERVICE_UNAVAILABLE}) {
            doThrow(new ApiException(code)).when(userDeleteService).delete(any(), any(), any());
            assertError(delete(target.toString(), ok, null), code.getHttpStatus().value(), code);
        }
    }

    /** XD-30: body (kể cả JSON hỏng hay có reason/userId) bị bỏ qua: 200 như không body, service chỉ nhận id từ đường dẫn. */
    @Test
    void bodyIsIgnored() throws Exception {
        String ok = bearer(List.of("user:delete"));
        for (String body : new String[] {"{\"reason\":\"x\",\"userId\":\"" + UUID.randomUUID() + "\"}", "not json", "[]", ""}) {
            MvcResult r = delete(target.toString(), ok, body);
            assertThat(r.getResponse().getStatus()).as(body).isEqualTo(200);
            assertThat(r.getResponse().getContentAsString()).doesNotContain("reason");
        }
        verify(userDeleteService, org.mockito.Mockito.times(4)).delete(any(), eq(target), any());
    }

    /** XD-33: POST/PUT trên /users/{id} (có user:read) → 405 với Allow là tập GET, PATCH, DELETE; DELETE /users → 405 Allow GET; thứ tự 401 → 403 → 405. */
    @Test
    void otherMethodsAre405WithAllowSet() throws Exception {
        for (HttpMethod method : new HttpMethod[] {HttpMethod.POST, HttpMethod.PUT}) {
            MvcResult r = mvc.perform(withHeader(MockMvcRequestBuilders.request(method, "/api/v1/users/" + target), "/api/v1/")
                    .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:read")))).andReturn();
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(allow(r)).containsExactlyInAnyOrder("GET", "PATCH", "DELETE");
            assertError(mvc.perform(withHeader(MockMvcRequestBuilders.request(method, "/api/v1/users/" + target), "/api/v1/"))
                    .andReturn(), 401, ErrorCode.MISSING_ACCESS_TOKEN);
            assertError(mvc.perform(withHeader(MockMvcRequestBuilders.request(method, "/api/v1/users/" + target), "/api/v1/")
                    .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:delete")))).andReturn(), 403, ErrorCode.FORBIDDEN);
        }
        MvcResult collection = mvc.perform(withHeader(MockMvcRequestBuilders.delete("/api/v1/users"), "/api/v1/")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:read")))).andReturn();
        assertError(collection, 405, ErrorCode.METHOD_NOT_ALLOWED);
        assertThat(collection.getResponse().getHeader("Allow")).isEqualTo("GET");
        assertError(mvc.perform(withHeader(MockMvcRequestBuilders.delete("/api/v1/users"), "/api/v1/")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:delete")))).andReturn(), 403, ErrorCode.FORBIDDEN);
        verify(userDeleteService, never()).delete(any(), any(), any());
    }

    /** DELETE trên đường dẫn sâu hơn không được định tuyến tới handler: bị chặn hoặc 404, không chạm service. */
    @Test
    void deeperPathsAreNotRouted() throws Exception {
        for (String path : new String[] {"/api/v1/users/" + target + "/roles", "/api/v1/users/x/y"}) {
            int status = mvc.perform(withHeader(MockMvcRequestBuilders.delete(path), "/api/v1/")
                    .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:delete", "user:read")))).andReturn()
                    .getResponse().getStatus();
            assertThat(status).as(path).isIn(401, 403, 404);
        }
        verify(userDeleteService, never()).delete(any(), any(), any());
    }

    /** XD-32: thiếu X-Client-Message-Id → 400 CLIENT_MESSAGE_ID_INVALID đến trước cả 401. */
    @Test
    void missingClientMessageIdIs400BeforeAuth() throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.delete("/api/v1/users/{id}", target)).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(r).path("error").path("code").asText()).isEqualTo("CLIENT_MESSAGE_ID_INVALID");
    }
}
