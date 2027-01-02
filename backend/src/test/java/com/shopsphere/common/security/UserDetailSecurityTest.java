package com.shopsphere.common.security;

import static com.shopsphere.support.TestClientMessageId.get;
import static com.shopsphere.support.TestClientMessageId.withHeader;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import com.shopsphere.identity.dto.UserDetailResponse;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Bảo mật và ràng buộc đường dẫn của {@code GET /api/v1/users/{id}} (ticket 0039, ADR 0025) với cấu hình bảo mật thật và
 * controller thật (service là mock): thứ tự 401 → 403 → 400 → 404, quyền {@code user:read} đọc từ claim {@code perms},
 * id sai UUID thành 400 {@code INVALID_UUID} không echo giá trị, {@code no-store} cho cả lỗi, các method khác bị từ chối.
 * Ánh xạ UD-04..11, 17..19, 23..25.
 */
@WebMvcTest
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ClockConfig.class})
class UserDetailSecurityTest {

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

    /** Dựng bộ phát token cùng cấu hình và đồng hồ với ứng dụng, đặt lại mock. */
    @BeforeEach
    void setUp() {
        reset(userDetailService);
        tokens = new JwtTokenService(props, clock);
        when(userDetailService.getById(any())).thenReturn(new UserDetailResponse(target, "customer01",
                "customer01@example.com", UserStatus.ACTIVE, List.of("CUSTOMER"), Instant.parse("2026-12-20T08:30:00Z"),
                Instant.parse("2026-12-25T08:30:00Z"), null, null));
    }

    private String bearer(List<String> perms) {
        return "Bearer " + tokens.issue(UUID.randomUUID(), List.of("X"), perms).value();
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private MvcResult call(String id, String authorization) throws Exception {
        var request = get("/api/v1/users/{id}", id);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mvc.perform(request).andReturn();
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

    /** UD-01, UD-17: token có user:read + UUID hợp lệ → 200 bao thành công, no-store, service nhận đúng id. */
    @Test
    void userReadAndValidUuidReturns200() throws Exception {
        MvcResult r = call(target.toString(), bearer(List.of("user:read")));

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(r.getResponse().getHeader("Cache-Control")).contains("no-store");
        JsonNode b = body(r);
        assertThat(b.path("success").asBoolean()).isTrue();
        assertThat(b.path("data").path("id").asText()).isEqualTo(target.toString());
        verify(userDetailService).getById(target);
    }

    /** UD-04: không có Authorization (hoặc lược đồ sai) → 401 MISSING_ACCESS_TOKEN, service không được gọi. */
    @Test
    void missingTokenIs401() throws Exception {
        assertError(call(target.toString(), null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        assertError(call(target.toString(), "Basic abc"), 401, ErrorCode.MISSING_ACCESS_TOKEN);
        verify(userDetailService, never()).getById(any());
    }

    /** UD-05: Bearer rác → 401 INVALID_ACCESS_TOKEN. */
    @Test
    void garbageTokenIs401() throws Exception {
        assertError(call(target.toString(), "Bearer abc.def.ghi"), 401, ErrorCode.INVALID_ACCESS_TOKEN);
        verify(userDetailService, never()).getById(any());
    }

    /** UD-08: token hợp lệ nhưng không có user:read (kể cả perms rỗng, quyền khác, sai chữ hoa/thường) → 403 dạng bao, không gọi service. */
    @Test
    void tokenWithoutUserReadIs403() throws Exception {
        for (List<String> perms : List.of(List.<String>of(), List.of("product:read", "role:manage"), List.of("USER:READ"),
                List.of("user:read "))) {
            assertError(call(target.toString(), bearer(perms)), 403, ErrorCode.FORBIDDEN);
        }
        verify(userDetailService, never()).getById(any());
    }

    /** UD-18: 403 đến trước 400 và 404: người không đủ quyền gửi id sai định dạng hay id không có thật vẫn chỉ nhận 403. */
    @Test
    void forbiddenComesBeforeUuidAndNotFound() throws Exception {
        assertError(call("abc", bearer(List.of())), 403, ErrorCode.FORBIDDEN);
        assertError(call(UUID.randomUUID().toString(), bearer(List.of())), 403, ErrorCode.FORBIDDEN);
        verify(userDetailService, never()).getById(any());
    }

    /** UD-19: không token + id sai định dạng → 401 (token trước UUID). */
    @Test
    void missingTokenComesBeforeUuid() throws Exception {
        assertError(call("abc", null), 401, ErrorCode.MISSING_ACCESS_TOKEN);
    }

    /** UD-09, UD-24: id sai định dạng → 400 INVALID_UUID dạng bao, không echo giá trị, service không được gọi. */
    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", "550e8400-e29b-41d4-a716-44665544000", "550e8400e29b41d4a716446655440000",
            "1-1-1-1-1", "550e8400-e29b-41d4-a716-44665544000g", "secret-marker-id"})
    void malformedIdIs400WithoutEcho(String id) throws Exception {
        MvcResult r = mvc.perform(withHeader(MockMvcRequestBuilders.get("/api/v1/users/" + id), "/api/v1/")
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:read")))).andReturn();

        assertError(r, 400, ErrorCode.INVALID_UUID);
        String text = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(text).doesNotContain("secret-marker-id").doesNotContain("550e8400").doesNotContain("123");
        verify(userDetailService, never()).getById(any());
    }

    /** UD-24: UUID chữ hoa hợp lệ → 200 (service nhận cùng giá trị). */
    @Test
    void upperCaseUuidIsAccepted() throws Exception {
        MvcResult r = call(target.toString().toUpperCase(), bearer(List.of("user:read")));

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        verify(userDetailService).getById(target);
    }

    /** UD-10, UD-11, UD-17: service ném USER_NOT_FOUND → 404 dạng bao có no-store. */
    @Test
    void notFoundIs404Envelope() throws Exception {
        when(userDetailService.getById(any())).thenThrow(new ApiException(ErrorCode.USER_NOT_FOUND));

        assertError(call(target.toString(), bearer(List.of("user:read"))), 404, ErrorCode.USER_NOT_FOUND);
    }

    /** UD-25: query thừa bị bỏ qua, chỉ dùng id của đường dẫn. */
    @Test
    void extraQueryParametersAreIgnored() throws Exception {
        UUID other = UUID.randomUUID();
        MvcResult r = mvc.perform(get("/api/v1/users/{id}?id={other}&status=LOCKED", target, other)
                .header(HttpHeaders.AUTHORIZATION, bearer(List.of("user:read")))).andReturn();

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        verify(userDetailService).getById(target);
    }

    private MvcResult callMethod(org.springframework.http.HttpMethod method, String path, String authorization)
            throws Exception {
        var request = withHeader(MockMvcRequestBuilders.request(method, path), "/api/v1/");
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mvc.perform(request).andReturn();
    }

    /** PATCH (ticket 0040) và DELETE (ticket 0042, quyền {@code user:delete}) đã có handler nên không còn là method sai. */
    private static final org.springframework.http.HttpMethod[] WRONG_METHODS = {org.springframework.http.HttpMethod.POST,
            org.springframework.http.HttpMethod.PUT};

    /** UD-30: có user:read + method sai trên /users/{id} → 405 METHOD_NOT_ALLOWED dạng bao, Allow: GET, no-store, service không được gọi. */
    @Test
    void wrongMethodWithUserReadIs405WithAllow() throws Exception {
        for (var method : WRONG_METHODS) {
            MvcResult r = callMethod(method, "/api/v1/users/" + target, bearer(List.of("user:read")));
            assertError(r, 405, ErrorCode.METHOD_NOT_ALLOWED);
            // Từ ticket 0042 route /users/{id} có GET, PATCH, DELETE: so Allow theo tập.
            assertThat(java.util.Arrays.stream(r.getResponse().getHeader("Allow").split("\\s*,\\s*")).collect(java.util.stream.Collectors.toSet()))
                    .as("Allow là tập GET, PATCH, DELETE (ticket 0042)").containsExactlyInAnyOrder("GET", "PATCH", "DELETE");
        }
        verify(userDetailService, never()).getById(any());
    }

    /** UD-31: không token + method sai → 401 (các mã token như cũ), không lộ 405. */
    @Test
    void wrongMethodWithoutTokenIs401() throws Exception {
        for (var method : WRONG_METHODS) {
            MvcResult none = callMethod(method, "/api/v1/users/" + target, null);
            assertError(none, 401, ErrorCode.MISSING_ACCESS_TOKEN);
            assertThat(none.getResponse().getHeader("Allow")).isNull();
            assertError(callMethod(method, "/api/v1/users/" + target, "Bearer abc.def.ghi"), 401,
                    ErrorCode.INVALID_ACCESS_TOKEN);
        }
    }

    /** UD-32: có token nhưng thiếu user:read + method sai → 403 FORBIDDEN, không có Allow. */
    @Test
    void wrongMethodWithoutUserReadIs403() throws Exception {
        for (var method : WRONG_METHODS) {
            MvcResult r = callMethod(method, "/api/v1/users/" + target, bearer(List.of("product:read")));
            assertError(r, 403, ErrorCode.FORBIDDEN);
            assertThat(r.getResponse().getHeader("Allow")).isNull();
        }
    }

    /** UD-33: id sai định dạng + method sai → 405 (method đến trước kiểm UUID vì không có handler). */
    @Test
    void wrongMethodWithMalformedIdIs405() throws Exception {
        assertError(callMethod(org.springframework.http.HttpMethod.POST, "/api/v1/users/abc", bearer(List.of("user:read"))),
                405, ErrorCode.METHOD_NOT_ALLOWED);
    }

    /** UD-23, UD-34: đường dẫn sâu hơn không lộ 405 dù method nào, và không bao giờ chạm service. */
    @Test
    void deeperPathsAreDeniedNever405() throws Exception {
        String bearer = bearer(List.of("user:read"));
        for (var method : new org.springframework.http.HttpMethod[] {org.springframework.http.HttpMethod.GET,
                org.springframework.http.HttpMethod.POST, org.springframework.http.HttpMethod.PUT,
                org.springframework.http.HttpMethod.PATCH, org.springframework.http.HttpMethod.DELETE}) {
            for (String path : new String[] {"/api/v1/users/" + target + "/roles", "/api/v1/users/x/y",
                    "/api/v1/users/search/x"}) {
                assertThat(callMethod(method, path, bearer).getResponse().getStatus()).as(method + " " + path)
                        .isIn(401, 403, 404);
            }
        }
        verify(userDetailService, never()).getById(any());
    }
}
