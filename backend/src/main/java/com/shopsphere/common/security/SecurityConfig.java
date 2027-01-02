package com.shopsphere.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.api.ApiResponseFactory;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.logging.CorrelationKeys;
import java.time.Clock;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Bảo mật nền: stateless, mở health, đăng ký, đăng nhập và sinh CAPTCHA; đăng xuất, {@code GET /auth/me}, đổi mật khẩu và {@code GET /users} và {@code GET /users/{id}} (kèm quyền
 * {@code user:read}) và {@code GET /roles} (quyền {@code role:read}, ADR 0029) yêu cầu access token Bearer (bộ xác thực tối thiểu, ADR 0020, 0021, 0022, 0024, 0025, chỉ áp cho các đường dẫn này); từ chối mọi thứ còn lại cho tới khi có ticket xác thực (lát 4); 401/403 dạng bao.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Đường dẫn đăng xuất: được áp bộ xác thực Bearer và được phép với request đã xác thực (ADR 0020). */
    private static final String LOGOUT_PATH = "/api/v1/auth/logout";

    /** Đường dẫn lấy thông tin người dùng hiện tại: cùng cơ chế Bearer với đăng xuất (ADR 0021 điểm 5). */
    private static final String ME_PATH = "/api/v1/auth/me";

    /** Đường dẫn đổi mật khẩu: cùng cơ chế Bearer với đăng xuất, chỉ POST (ticket 0034, ADR 0022 điểm 5). */
    private static final String CHANGE_PASSWORD_PATH = "/api/v1/auth/change-password";

    /** Danh sách user: chỉ GET, cần Bearer và quyền {@code user:read} trong claim {@code perms} (ticket 0038, ADR 0024 điểm 1). */
    private static final String USERS_PATH = "/api/v1/users";

    /** Chi tiết user: đúng một đoạn sau {@code /users}, chỉ GET, cùng quyền {@code user:read} (ticket 0039, ADR 0025 điểm 3). */
    private static final String USER_DETAIL_PATH = "/api/v1/users/*";

    /** Mã quyền cập nhật user (khớp {@code PermissionCode.USER_UPDATE}), áp cho {@code PATCH /users/{id}} (ticket 0040, ADR 0026 điểm 3). */
    private static final String USER_UPDATE_AUTHORITY = "user:update";

    /** Danh sách vai trò: chỉ GET, cần Bearer và quyền {@code role:read} trong claim {@code perms} (ticket 0043, ADR 0029); đúng một đoạn, không có {@code /roles/*}. */
    private static final String ROLES_PATH = "/api/v1/roles";

    /** Vai trò theo id: đúng một đoạn sau {@code /roles}; chỉ PATCH và DELETE có handler (ticket 0045, ADR 0031 điểm 10; ticket 0046, ADR 0032 điểm 11), {@code /roles/x/y} vẫn denyAll. */
    private static final String ROLE_DETAIL_PATH = "/api/v1/roles/*";

    /** Mã quyền xem vai trò (khớp {@code PermissionCode.ROLE_READ}); mở mọi method để method sai ra 405 + Allow: GET sau 401, 403. */
    private static final String ROLE_READ_AUTHORITY = "role:read";

    /** Mã quyền tạo vai trò (khớp {@code PermissionCode.ROLE_MANAGE}), áp cho {@code POST /roles} (ticket 0044, ADR 0030 điểm 3). */
    private static final String ROLE_MANAGE_AUTHORITY = "role:manage";

    /** Mã quyền xóa mềm user (khớp {@code PermissionCode.USER_DELETE}), áp cho {@code DELETE /users/{id}} (ticket 0042, ADR 0028 điểm 3). */
    private static final String USER_DELETE_AUTHORITY = "user:delete";

    /** Mã quyền xem danh sách user (khớp {@code PermissionCode.USER_READ}; {@code common} không phụ thuộc module identity). */
    private static final String USER_READ_AUTHORITY = "user:read";

    /** Bộ kiểm access token dùng chung cấu hình {@code app.jwt.*} và đồng hồ với {@code JwtTokenService}. */
    @Bean
    AccessTokenVerifier accessTokenVerifier(AppProperties props, Clock clock) {
        return new AccessTokenVerifier(props, clock);
    }

    /**
     * Chuỗi lọc chính: không session, CSRF tắt (API token), health, đăng ký và đăng nhập mở, đăng xuất và /me cần Bearer
     * hợp lệ; còn lại từ chối.
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper mapper, ApiResponseFactory responses,
            AccessTokenVerifier verifier) throws Exception {
        AuthenticationEntryPoint entryPoint = entryPoint(mapper, responses);
        http
                .csrf(AbstractHttpConfigurer::disable) // stateless token API, no cookie session to protect
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        // Đăng ký công khai: mở đúng một đường dẫn và đúng phương thức POST (ticket 0028).
                        // Thêm phiên bản API mới (ADR 0017): mỗi phiên bản của một endpoint công khai phải được mở TƯỜNG MINH
                        // bằng một dòng riêng (ví dụ POST "/api/v2/auth/register"); KHÔNG dùng ký tự thay thế cho số phiên bản
                        // ("/api/v*/..."), để đường dẫn của phiên bản mới không bị mở âm thầm. Phiên bản chưa mở rơi vào denyAll.
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register").permitAll()
                        // Đăng nhập công khai (ticket 0031): đúng một đường dẫn, đúng phương thức POST.
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        // Sinh CAPTCHA công khai (ticket 0035): đúng một đường dẫn, đúng phương thức POST, không đọc body.
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/captcha").permitAll()
                        // Đăng xuất (ticket 0032): chỉ POST, và chỉ khi BearerAuthenticationFilter đã xác thực access token.
                        .requestMatchers(HttpMethod.POST, LOGOUT_PATH).authenticated()
                        // Người dùng hiện tại (ticket 0033): chỉ GET; trạng thái tài khoản do service kiểm, không phải bộ lọc.
                        .requestMatchers(HttpMethod.GET, ME_PATH).authenticated()
                        // Đổi mật khẩu (ticket 0034): chỉ POST; trạng thái tài khoản và mật khẩu hiện tại do service kiểm.
                        .requestMatchers(HttpMethod.POST, CHANGE_PASSWORD_PATH).authenticated()
                        // Danh sách user (ticket 0038) và chi tiết user (ticket 0039): quyền kiểm bằng claim perms, không tra DB;
                        // thiếu quyền → 403 FORBIDDEN dạng bao, 403 đến trước kiểm UUID và tra DB (ADR 0025 điểm 3).
                        // Mọi method (không chỉ GET) đều phải qua Bearer + user:read, rồi Spring MVC mới trả 405 + Allow cho method
                        // không có handler (ADR 0025 điểm 10): không token → 401, thiếu quyền → 403, đủ quyền → 405. Controller chỉ
                        // có GET nên không method ghi nào chạm tới dữ liệu. Đường dẫn sâu hơn không khớp hai mẫu này → denyAll.
                        // PATCH /users/{id} (ticket 0040) cần user:update (độc lập với user:read) và phải khai báo TRƯỚC dòng chung
                        // bên dưới; thiếu quyền → 403 FORBIDDEN dạng bao, đến trước kiểm UUID, body và tra DB.
                        .requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasAuthority(USER_UPDATE_AUTHORITY)
                        // DELETE /users/{id} (ticket 0042) cần user:delete, cũng khai báo trước dòng chung; DELETE /users (không id)
                        // vẫn rơi vào dòng chung user:read rồi 405 Allow: GET.
                        .requestMatchers(HttpMethod.DELETE, USER_DETAIL_PATH).hasAuthority(USER_DELETE_AUTHORITY)
                        .requestMatchers(USERS_PATH, USER_DETAIL_PATH).hasAuthority(USER_READ_AUTHORITY)
                        // Danh sách vai trò (ticket 0043): mọi method qua Bearer + role:read rồi Spring MVC trả 405 + Allow: GET cho
                        // method không có handler (401 → 403 → 405). Chỉ kiểm permission, không kiểm thêm role ADMIN (ADR 0029 điểm 2).
                        // Tạo vai trò (ticket 0044): POST cần role:manage, khai báo TRƯỚC dòng chung; method khác vẫn role:read rồi
                        // 405 Allow: GET, POST. /roles/{id}: xem ngay bên dưới (ticket 0045).
                        .requestMatchers(HttpMethod.POST, ROLES_PATH).hasAuthority(ROLE_MANAGE_AUTHORITY)
                        .requestMatchers(ROLES_PATH).hasAuthority(ROLE_READ_AUTHORITY)
                        // Sửa vai trò (ticket 0045): PATCH /roles/{id} cần role:manage; method khác trên /roles/{id} cần role:read rồi
                        // 405 Allow: PATCH (401 → 403 → 405). Đoạn nhiều tầng (/roles/x/y) không khớp mẫu nào → denyAll.
                        .requestMatchers(HttpMethod.PATCH, ROLE_DETAIL_PATH).hasAuthority(ROLE_MANAGE_AUTHORITY)
                        // Xóa mềm vai trò (ticket 0046): DELETE /roles/{id} cũng cần role:manage, khai báo trước dòng chung; method khác
                        // trên /roles/{id} vẫn role:read rồi 405 Allow: PATCH, DELETE.
                        .requestMatchers(HttpMethod.DELETE, ROLE_DETAIL_PATH).hasAuthority(ROLE_MANAGE_AUTHORITY)
                        .requestMatchers(ROLE_DETAIL_PATH).hasAuthority(ROLE_READ_AUTHORITY)
                        .anyRequest().denyAll())
                .addFilterBefore(new BearerAuthenticationFilter(verifier,
                        new OrRequestMatcher(
                                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, LOGOUT_PATH),
                                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, ME_PATH),
                                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, CHANGE_PASSWORD_PATH),
                                PathPatternRequestMatcher.withDefaults().matcher(USERS_PATH),
                                PathPatternRequestMatcher.withDefaults().matcher(USER_DETAIL_PATH),
                                PathPatternRequestMatcher.withDefaults().matcher(ROLES_PATH),
                                PathPatternRequestMatcher.withDefaults().matcher(ROLE_DETAIL_PATH)),
                        entryPoint), AuthorizationFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDenied(mapper, responses)));
        return http.build();
    }

    /** CORS cho {@code /api/**} theo danh sách origin cấu hình. */
    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties props) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(props.cors().allowedOrigins());
        // Cookie refresh token cần gửi kèm request cross-origin (client dùng credentials: include): bắt buộc origin cụ thể,
        // không bao giờ "*" (ADR 0019 điểm 6); CorrelationFilter đọc cùng cấu hình này cho phản hồi 400 của nó.
        config.setAllowCredentials(true);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        // Client gửi được X-Client-Message-Id và đọc được hai header tương quan của phản hồi (ADR 0018).
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", CorrelationKeys.CLIENT_MESSAGE_ID_HEADER));
        config.setExposedHeaders(List.of(CorrelationKeys.REQUEST_ID_HEADER, CorrelationKeys.CLIENT_MESSAGE_ID_HEADER));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    /**
     * 401 dạng bao khi chưa đăng nhập: mã cụ thể của {@link AccessTokenException} (thiếu, sai, hết hạn, sai loại token),
     * còn lại {@code UNAUTHORIZED}. Mọi 401 cùng cấu trúc; thông điệp lấy từ {@link ErrorCode}, không lộ chi tiết nội bộ.
     */
    private static AuthenticationEntryPoint entryPoint(ObjectMapper mapper, ApiResponseFactory responses) {
        return (request, response, ex) -> write(mapper, response,
                ex instanceof AccessTokenException token ? token.getErrorCode() : ErrorCode.UNAUTHORIZED, responses);
    }

    /** 403 dạng bao khi đã đăng nhập nhưng bị từ chối. */
    private static AccessDeniedHandler accessDenied(ObjectMapper mapper, ApiResponseFactory responses) {
        return (request, response, ex) -> write(mapper, response, ErrorCode.FORBIDDEN, responses);
    }

    /** Ghi body lỗi {@code ApiResponse} dạng JSON UTF-8 với status của mã lỗi. */
    private static void write(ObjectMapper mapper, jakarta.servlet.http.HttpServletResponse response,
            ErrorCode errorCode, ApiResponseFactory responses) throws java.io.IOException {
        response.setStatus(errorCode.getHttpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        mapper.writeValue(response.getOutputStream(), responses.failure(errorCode));
    }
}
