package com.shopsphere.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static com.shopsphere.support.TestClientMessageId.get;
import static com.shopsphere.support.TestClientMessageId.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.api.ApiResponseFactory;
import com.shopsphere.common.config.ClockConfig;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.shopsphere.identity.service.AuthLoginService;
import com.shopsphere.identity.service.AuthCurrentUserService;
import com.shopsphere.identity.service.AuthChangePasswordService;
import com.shopsphere.identity.service.AuthLogoutService;
import com.shopsphere.identity.service.AuthRegistrationService;
import com.shopsphere.identity.service.CaptchaService;
import com.shopsphere.identity.service.RoleCreateService;
import com.shopsphere.identity.service.RoleDeleteService;
import com.shopsphere.identity.service.RoleListService;
import com.shopsphere.identity.service.RoleUpdateService;
import com.shopsphere.identity.service.UserDetailService;
import com.shopsphere.identity.service.UserDeleteService;
import com.shopsphere.identity.service.UserUpdateService;
import com.shopsphere.identity.service.UserListService;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Kiểm cấu hình bảo mật thật ({@link SecurityConfig}, vẫn {@code denyAll}) trả 401/403 đúng dạng bao.
 * Ánh xạ TC (ticket 0027): TC-12 (mức MockMvc), TC-13, TC-15.
 */
@WebMvcTest
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, ApiResponseFactory.class, ClockConfig.class})
class SecurityEnvelopeTest {

    /** Controller đăng ký (ticket 0028) được quét vào slice MVC; service của nó được thay bằng mock vì test này chỉ kiểm bảo mật. */
    @MockitoBean
    AuthRegistrationService registrationService;

    /** Controller cũng nhận service đăng nhập (ticket 0031); cũng chỉ cần mock để dựng được slice. */
    @MockitoBean
    AuthLoginService loginService;

    /** Và service đăng xuất (ticket 0032). */
    @MockitoBean
    AuthLogoutService logoutService;

    /** Và service người dùng hiện tại (ticket 0033). */
    @MockitoBean
    AuthCurrentUserService currentUserService;

    /** Và service đổi mật khẩu (ticket 0034). */
    @MockitoBean
    AuthChangePasswordService changePasswordService;

    /** Và service sinh CAPTCHA (ticket 0035, controller công khai thứ ba). */
    @MockitoBean
    CaptchaService captchaService;

    /** Và service danh sách user (ticket 0038); chi tiết bảo mật của endpoint này ở {@code UserListSecurityTest}. */
    @MockitoBean
    UserListService userListService;

    /** Và service chi tiết user (ticket 0039); chi tiết bảo mật của endpoint này ở {@code UserDetailSecurityTest}. */
    @MockitoBean
    UserDetailService userDetailService;

    /** Và service cập nhật user (ticket 0040); chi tiết bảo mật của endpoint này ở {@code UserUpdateSecurityTest}. */
    @MockitoBean
    UserUpdateService userUpdateService;

    @MockitoBean
    UserDeleteService userDeleteService;

    /** Và service danh sách vai trò (ticket 0043); chi tiết bảo mật ở {@code RoleListSecurityTest}. */
    @MockitoBean
    RoleListService roleListService;

    /** Và service tạo vai trò (ticket 0044); chi tiết bảo mật ở {@code RoleCreateSecurityTest}. */
    @MockitoBean
    RoleCreateService roleCreateService;

    /** Và service sửa vai trò (ticket 0045); chi tiết bảo mật ở {@code RoleUpdateSecurityTest}. */
    @MockitoBean
    RoleUpdateService roleUpdateService;

    /** Và service xóa vai trò (ticket 0046); chi tiết bảo mật ở {@code RoleDeleteSecurityTest}. */
    @MockitoBean
    RoleDeleteService roleDeleteService;

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    /** Đọc body UTF-8 thành cây JSON. */
    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** TC-12: chưa đăng nhập là 401 UNAUTHORIZED dạng bao, Content-Type JSON, timestamp ISO UTC có Z. */
    @Test
    void anonymousGets401Envelope() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/anything")).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(401);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
        JsonNode body = body(result);
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.has("data")).isFalse();
        assertThat(body.get("error").get("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(body.get("error").get("message").asText()).isEqualTo(ErrorCode.UNAUTHORIZED.getMessage());
        assertThat(body.get("error").get("details").isObject()).isTrue();
        assertThat(body.get("timestamp").asText()).endsWith("Z").matches("\\d{4}-\\d{2}-\\d{2}T.*Z");
    }

    /** TC-12: bảo mật chạy trước khi đọc body, nên JSON sai tới đường dẫn bị chặn cũng là 401 (không phải 400). */
    @Test
    void malformedJsonToDeniedPathIs401() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/anything").contentType(MediaType.APPLICATION_JSON)
                .content("{nope")).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(401);
        assertThat(body(result).get("error").get("code").asText()).isEqualTo("UNAUTHORIZED");
    }

    /** TC-13: đã đăng nhập nhưng vẫn denyAll là 403 FORBIDDEN dạng bao. */
    @Test
    @WithMockUser
    void authenticatedButDeniedGets403Envelope() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/anything")).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        JsonNode body = body(result);
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("error").get("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(body.get("error").get("message").asText()).isEqualTo(ErrorCode.FORBIDDEN.getMessage());
    }
}
