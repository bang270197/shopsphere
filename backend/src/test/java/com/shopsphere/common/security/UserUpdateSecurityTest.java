package com.shopsphere.common.security;

import static com.shopsphere.support.TestClientMessageId.withHeader;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.UpdateUserRequest;
import com.shopsphere.identity.dto.UserUpdateResponse;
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
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
 * Bảo mật và ràng buộc đầu vào của {@code PATCH /api/v1/users/{id}} (ticket 0040, ADR 0026) với cấu hình bảo mật thật và
 * controller thật (service là mock): thứ tự 401 → 403 → 400 {@code INVALID_UUID} → body; quyền {@code user:update} đọc từ
 * claim {@code perms} và độc lập với {@code user:read}; {@code no-store}; người gọi lấy từ {@code sub}. Ánh xạ UU-04..09, 13..17, 45..48.
 */
@WebMvcTest
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ClockConfig.class})
class UserUpdateSecurityTest {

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
    private JwtTokenService tokens;

    /** Dựng bộ phát token cùng cấu hình với ứng dụng, đặt lại mock. */
    @BeforeEach
    void setUp() {
        reset(userUpdateService, userDetailService);
        tokens = new JwtTokenService(props, clock);
        when(userUpdateService.update(any(), any(), any(), any())).thenReturn(new UserUpdateResponse(target, "customer01",
                "new@example.com", UserStatus.ACTIVE, Instant.parse("2026-12-28T09:30:00Z"), 0));
    }

    private String bearer(List<String> perms) {
        return "Bearer " + tokens.issue(UUID.randomUUID(), List.of("X"), perms).value();
    }

    private MvcResult patch(String id, String authorization, String body) throws Exception {
        MockHttpServletRequestBuilder request = withHeader(MockMvcRequestBuilders.patch("/api/v1/users/{id}", id), "/api/v1/")
                .contentType(MediaType.APPLICATION_JSON);
        if (body != null) {
            request = request.content(body);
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

    /** UU-01, UU-43: có user:update + id hợp lệ + body hợp lệ → 200 bao thành công, no-store; service nhận đúng người gọi (sub), id đích và request đã chuẩn hóa. */
    @Test
    void userUpdateAndValidRequestReturns200() throws Exception {
        UUID actor = UUID.randomUUID();
        String token = "Bearer " + tokens.issue(actor, List.of("ADMIN"), List.of("user:update")).value();

        MvcResult r = patch(target.toString(), token, "{\"email\":\"  New@Example.com \"}");

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(r.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(body(r).path("success").asBoolean()).isTrue();
        assertThat(body(r).path("data").path("id").asText()).isEqualTo(target.toString());
        ArgumentCaptor<UpdateUserRequest> request = ArgumentCaptor.forClass(UpdateUserRequest.class);
        verify(userUpdateService).update(eq(actor), eq(target), request.capture(), any());
        assertThat(request.getValue().email()).isEqualTo("New@Example.com");
        assertThat(request.getValue().username()).isNull();
    }

    /** UU-04: không có Authorization hoặc lược đồ sai → 401 MISSING_ACCESS_TOKEN; Bearer rác → INVALID_ACCESS_TOKEN; service không được gọi. */
    @Test
    void tokenProblemsAre401() throws Exception {
        assertError(patch(target.toString(), null, "{\"email\":\"a@b.com\"}"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(patch(target.toString(), "Basic abc", "{\"email\":\"a@b.com\"}"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(patch(target.toString(), "Bearer abc.def.ghi", "{}"), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        assertError(patch("abc", null, "not json"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        verify(userUpdateService, never()).update(any(), any(), any(), any());
    }

    /** UU-06, UU-48: chỉ có user:read (hoặc quyền khác, hoặc không quyền) → 403 FORBIDDEN; user:update độc lập với user:read. */
    @Test
    void withoutUserUpdateIs403() throws Exception {
        for (List<String> perms : List.of(List.<String>of(), List.of("user:read"), List.of("role:manage", "user:read"))) {
            assertError(patch(target.toString(), bearer(perms), "{\"email\":\"a@b.com\"}"), 403, ErrorCode.FORBIDDEN);
        }
        verify(userUpdateService, never()).update(any(), any(), any(), any());
    }

    /** UU-48: token chỉ có user:update (không user:read) vẫn PATCH được. */
    @Test
    void userUpdateAloneIsEnough() throws Exception {
        assertThat(patch(target.toString(), bearer(List.of("user:update")), "{\"status\":\"LOCKED\"}").getResponse().getStatus())
                .isEqualTo(200);
    }

    /** UU-07: thiếu quyền → 403 đến trước INVALID_UUID, body hỏng, body rỗng; không dò được user. */
    @Test
    void forbiddenComesBeforeUuidAndBodyChecks() throws Exception {
        String noPerm = bearer(List.of("user:read"));

        assertError(patch("abc", noPerm, "{\"email\":\"a@b.com\"}"), 403, ErrorCode.FORBIDDEN);
        assertError(patch(target.toString(), noPerm, "not json"), 403, ErrorCode.FORBIDDEN);
        assertError(patch(target.toString(), noPerm, ""), 403, ErrorCode.FORBIDDEN);
        assertError(patch(target.toString(), noPerm, "{}"), 403, ErrorCode.FORBIDDEN);
    }

    /** UU-09: có quyền + id sai định dạng → 400 INVALID_UUID (đến trước kiểm body), không echo giá trị, service không được gọi. */
    @Test
    void malformedIdIs400BeforeBody() throws Exception {
        String ok = bearer(List.of("user:update"));

        MvcResult r = patch("marker-secret-id", ok, "not json");

        assertError(r, 400, ErrorCode.INVALID_UUID);
        assertThat(r.getResponse().getContentAsString()).doesNotContain("marker-secret-id");
        assertError(patch("550e8400-e29b-41d4-a716-44665544000", ok, "{}"), 400, ErrorCode.INVALID_UUID);
        verify(userUpdateService, never()).requireUpdatable(any(), any());
        verify(userUpdateService, never()).update(any(), any(), any(), any());
    }

    /** UU-13..17: body sai → mã lỗi đúng (INVALID_REQUEST, UNSUPPORTED_FIELD, VALIDATION_ERROR) và details không echo giá trị. */
    @Test
    void badBodiesMapToContractCodes() throws Exception {
        String ok = bearer(List.of("user:update"));
        String id = target.toString();

        // UV-10, UV-11, UV-12: body {} hoặc không có body → INVALID_REQUEST (không còn mã riêng cho body rỗng).
        assertError(patch(id, ok, "{}"), 400, ErrorCode.INVALID_REQUEST);
        assertError(patch(id, ok, null), 400, ErrorCode.INVALID_REQUEST);
        assertError(patch(id, ok, "[]"), 400, ErrorCode.INVALID_REQUEST);
        assertError(patch(id, ok, "{\"email\":"), 400, ErrorCode.INVALID_REQUEST);
        assertError(patch(id, ok, "{\"roles\":[\"ADMIN\"],\"email\":\"a@b.com\"}"), 400, ErrorCode.UNSUPPORTED_FIELD);
        MvcResult validation = patch(id, ok, "{\"email\":null,\"username\":\"abc\"}");
        assertError(validation, 400, ErrorCode.VALIDATION_ERROR);
        assertThat(body(validation).path("error").path("details").fieldNames()).toIterable()
                .containsExactlyInAnyOrder("email", "username");
        assertThat(validation.getResponse().getContentAsString()).doesNotContain("abc");
        verify(userUpdateService, never()).update(any(), any(), any(), any());
    }

    /**
     * UV-13, UV-14: thứ tự ADR 0027 điểm 3. Id không tồn tại + body sai → 404 (kiểm tra trước, body chưa được đọc);
     * chính mình + body sai → 403 SELF_UPDATE_NOT_ALLOWED; service ghi không được gọi.
     */
    @Test
    void notFoundAndSelfComeBeforeBodyValidation() throws Exception {
        String ok = bearer(List.of("user:update"));
        String id = target.toString();
        org.mockito.Mockito.doThrow(new ApiException(ErrorCode.USER_NOT_FOUND)).when(userUpdateService)
                .requireUpdatable(any(), eq(target));
        for (String bad : new String[] {"{}", null, "not json", "[]", "{\"status\":\"FOO\"}", "{\"roles\":[]}"}) {
            assertError(patch(id, ok, bad), 404, ErrorCode.USER_NOT_FOUND);
        }
        org.mockito.Mockito.doThrow(new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED)).when(userUpdateService)
                .requireUpdatable(any(), eq(target));
        for (String bad : new String[] {"{}", null, "not json", "{\"status\":\"FOO\"}", "{\"roles\":[]}"}) {
            assertError(patch(id, ok, bad), 403, ErrorCode.SELF_UPDATE_NOT_ALLOWED);
        }
        verify(userUpdateService, never()).update(any(), any(), any(), any());
    }

    /** UV-16: user đích tồn tại và khác mình: kiểm tra trước qua, body sai → 400 đúng mã; update không được gọi. */
    @Test
    void validTargetWithBadBodyIs400() throws Exception {
        assertError(patch(target.toString(), bearer(List.of("user:update")), "{}"), 400, ErrorCode.INVALID_REQUEST);
        verify(userUpdateService).requireUpdatable(any(), eq(target));
        verify(userUpdateService, never()).update(any(), any(), any(), any());
    }

    /** UV-01: data của 200 gọn đúng sáu khóa, không có trường thừa. */
    @Test
    void successDataHasExactlySixKeys() throws Exception {
        MvcResult r = patch(target.toString(), bearer(List.of("user:update")), "{\"email\":\"new@example.com\"}");

        List<String> names = new java.util.ArrayList<>();
        body(r).path("data").fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("id", "username", "email", "status", "updatedAt", "revokedSessions");
    }

    /** UU-46: Content-Type khác JSON hoặc thiếu → 415 UNSUPPORTED_MEDIA_TYPE dạng bao. */
    @Test
    void nonJsonContentTypeIs415() throws Exception {
        String ok = bearer(List.of("user:update"));

        MvcResult text = mvc.perform(withHeader(MockMvcRequestBuilders.patch("/api/v1/users/{id}", target), "/api/v1/")
                .contentType(MediaType.TEXT_PLAIN).content("{\"email\":\"a@b.com\"}")
                .header(HttpHeaders.AUTHORIZATION, ok)).andReturn();
        MvcResult none = mvc.perform(withHeader(MockMvcRequestBuilders.patch("/api/v1/users/{id}", target), "/api/v1/")
                .content("{\"email\":\"a@b.com\"}").header(HttpHeaders.AUTHORIZATION, ok)).andReturn();

        assertError(text, 415, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
        assertError(none, 415, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    /** UU-08: lỗi nghiệp vụ của service (403 SELF_UPDATE_NOT_ALLOWED, 404, 409) ra đúng status và mã dạng bao, no-store. */
    @Test
    void serviceErrorsAreEnveloped() throws Exception {
        String ok = bearer(List.of("user:update"));
        for (ErrorCode code : new ErrorCode[] {ErrorCode.SELF_UPDATE_NOT_ALLOWED, ErrorCode.USER_NOT_FOUND,
                ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED, ErrorCode.USERNAME_ALREADY_EXISTS, ErrorCode.EMAIL_ALREADY_EXISTS,
                ErrorCode.SERVICE_UNAVAILABLE}) {
            org.mockito.Mockito.doThrow(new ApiException(code)).when(userUpdateService).update(any(), any(), any(), any());

            assertError(patch(target.toString(), ok, "{\"email\":\"a@b.com\"}"), code.getHttpStatus().value(), code);
        }
    }

    /** UU-47: PATCH trên /users (bộ sưu tập) và đường dẫn sâu hơn không phải handler PATCH: 405 hoặc bị chặn, không chạm service. */
    @Test
    void patchOnCollectionAndDeeperPathsIsNotRouted() throws Exception {
        MvcResult collection = mvc.perform(withHeader(MockMvcRequestBuilders.request(HttpMethod.PATCH, "/api/v1/users"),
                "/api/v1/").contentType(MediaType.APPLICATION_JSON).content("{}")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:read")))).andReturn();
        assertError(collection, 405, ErrorCode.METHOD_NOT_ALLOWED);
        assertThat(collection.getResponse().getHeader("Allow")).isEqualTo("GET");

        for (String path : new String[] {"/api/v1/users/" + target + "/roles", "/api/v1/users/x/y"}) {
            int status = mvc.perform(withHeader(MockMvcRequestBuilders.request(HttpMethod.PATCH, path), "/api/v1/")
                    .contentType(MediaType.APPLICATION_JSON).content("{}")
                    .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:update", "user:read")))).andReturn()
                    .getResponse().getStatus();
            assertThat(status).as(path).isIn(401, 403, 404);
        }
        verify(userUpdateService, never()).update(any(), any(), any(), any());
    }

    /** UU-47: GET /users/{id} vẫn cần user:read (user:update không thay được), POST/PUT vẫn 405 cho người có user:read (DELETE có handler từ ticket 0042). */
    @Test
    void getStillNeedsUserReadAndOtherMethodsStay405() throws Exception {
        MvcResult getWithUpdateOnly = mvc.perform(withHeader(MockMvcRequestBuilders.get("/api/v1/users/{id}", target),
                "/api/v1/").header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:update")))).andReturn();
        assertError(getWithUpdateOnly, 403, ErrorCode.FORBIDDEN);

        for (HttpMethod method : new HttpMethod[] {HttpMethod.POST, HttpMethod.PUT}) {
            MvcResult r = mvc.perform(withHeader(MockMvcRequestBuilders.request(method, "/api/v1/users/" + target),
                    "/api/v1/").header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:read")))).andReturn();
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            assertThat(java.util.Arrays.stream(r.getResponse().getHeader("Allow").split("\\s*,\\s*")).collect(java.util.stream.Collectors.toSet()))
                    .as("Allow là tập GET, PATCH, DELETE (ticket 0042)").containsExactlyInAnyOrder("GET", "PATCH", "DELETE");
        }
    }
}
