package com.shopsphere.identity.controller;

import com.shopsphere.common.api.ApiResponse;
import com.shopsphere.common.api.BaseController;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.dto.ChangePasswordRequest;
import com.shopsphere.identity.dto.ChangePasswordResponse;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.CurrentUserResponse;
import com.shopsphere.identity.dto.LoginRequest;
import com.shopsphere.identity.dto.LoginResponse;
import com.shopsphere.identity.dto.LoginResult;
import com.shopsphere.identity.dto.LogoutResponse;
import com.shopsphere.identity.dto.RegisterRequest;
import com.shopsphere.identity.dto.RegisterResponse;
import com.shopsphere.identity.service.AuthChangePasswordService;
import com.shopsphere.identity.service.AuthCurrentUserService;
import com.shopsphere.identity.service.AuthLoginService;
import com.shopsphere.identity.service.AuthLogoutService;
import com.shopsphere.identity.service.AuthRegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.log4j.Log4j2;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Các endpoint xác thực công khai của module identity. Đường dẫn khai báo không có tiền tố; {@code ApiPrefixConfig}
 * thêm {@code /api/v1}. {@code clientMessageId} hợp lệ do {@code CorrelationFilter} đặt vào thuộc tính request (ADR 0018). Controller chỉ nhận request và gọi service (ADR 0010), không có nghiệp vụ;
 * dựng response bằng method của {@link BaseController} (ADR 0016).
 */
@Log4j2
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthController extends BaseController {

    /** Tên cookie chứa refresh token (ADR 0019 điểm 6). */
    static final String REFRESH_COOKIE_NAME = "refresh_token";

    /**
     * Đường dẫn giới hạn của cookie: trình duyệt chỉ gửi cookie tới {@code /api/v1/auth/**} (refresh/logout sau này).
     * Phải khớp tiền tố {@code /api/v1} do {@code ApiPrefixConfig} thêm cho controller này; đổi phiên bản API thì cập
     * nhật cùng lúc (test cookie sẽ hỏng nếu lệch).
     */
    static final String REFRESH_COOKIE_PATH = "/api/v1/auth";

    AuthRegistrationService registrationService;
    AuthLoginService loginService;
    AuthLogoutService logoutService;
    AuthCurrentUserService currentUserService;
    AuthChangePasswordService changePasswordService;
    AppProperties props;

    /**
     * Đăng ký tài khoản CUSTOMER (public). Trả {@code 201} kèm thông tin tài khoản; không đăng nhập, không token,
     * không cookie. IP lấy từ {@code getRemoteAddr()} (chưa tin {@code X-Forwarded-For}).
     */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<RegisterResponse>> register(@Valid @RequestBody RegisterRequest request,
            HttpServletRequest http) {
        RegisterResponse data = registrationService.register(request, clientOf(http));
        return created(data);
    }

    /**
     * Đăng nhập (public, ADR 0019). Thành công: {@code 200} với access token trong JSON và refresh token trong cookie
     * {@code HttpOnly} ({@code Set-Cookie}), không bao giờ trong JSON. Sau xác thực, {@code userId} được đặt vào MDC để
     * các dòng log tiếp theo của request mang nó, và luôn dọn trong {@code finally} (luồng được dùng lại).
     */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request,
            HttpServletRequest http) {
        LoginResult result = loginService.login(request, clientOf(http));
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, result.body().user().id().toString());
            log.info("Đăng nhập thành công");
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, refreshCookie(result).toString())
                    .body(success(result.body()).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /**
     * Đăng xuất khỏi mọi thiết bị (ADR 0020). Cần access token Bearer (đã được {@code BearerAuthenticationFilter} kiểm);
     * {@code userId} lấy từ {@code sub} của token, không bao giờ từ request. Không có thân request; cookie refresh (nếu
     * có) không dùng để xác thực. Thành công: {@code 200} kèm {@code Set-Cookie} xóa refresh token (cùng tên, {@code Path},
     * {@code HttpOnly}, {@code SameSite}, {@code Secure} như lúc đăng nhập, {@code Max-Age=0}) và {@code Cache-Control:
     * no-store}. {@code userId} được đặt vào MDC trước khi gọi service để log của lượt này mang nó, và luôn dọn trong
     * {@code finally}.
     */
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<LogoutResponse>> logout(
            @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId, HttpServletRequest http) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            LogoutResponse data = logoutService.logout(userId, clientOf(http));
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, clearedRefreshCookie().toString())
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /**
     * Thông tin người dùng hiện tại (ticket 0033, ADR 0021). Cần access token Bearer (đã được
     * {@code BearerAuthenticationFilter} kiểm); {@code userId} lấy từ {@code sub}, không bao giờ từ query, header hay
     * body. Vai trò đọc từ DB, không từ JWT. Thành công: {@code 200} kèm {@code Cache-Control: no-store}. Tài khoản
     * không tồn tại → 401, đã xóa mềm hoặc không {@code ACTIVE} → 403 do service quyết định. {@code userId} được đặt vào
     * MDC trước khi gọi service và luôn dọn trong {@code finally}.
     */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<CurrentUserResponse>> me(
            @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            CurrentUserResponse data = currentUserService.getCurrentUser(userId);
            log.info("Lấy thông tin người dùng hiện tại thành công");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /**
     * Đổi mật khẩu của người dùng đang đăng nhập (ticket 0034, ADR 0022). Cần access token Bearer; {@code userId} lấy từ
     * {@code sub}, không bao giờ từ body. Thành công: {@code 200} kèm {@code Set-Cookie} xóa refresh token (cùng thuộc tính
     * như đăng nhập/đăng xuất, {@code Max-Age=0}) và {@code Cache-Control: no-store}; không cấp token mới, client phải đăng
     * nhập lại. Lỗi → không cookie. {@code userId} được đặt vào MDC trước khi gọi service và luôn dọn trong
     * {@code finally}; không log mật khẩu.
     */
    @PostMapping("/change-password")
    public ResponseEntity<ApiResponse<ChangePasswordResponse>> changePassword(
            @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId,
            @Valid @RequestBody ChangePasswordRequest request, HttpServletRequest http) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            ChangePasswordResponse data = changePasswordService.changePassword(userId, request, clientOf(http));
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, clearedRefreshCookie().toString())
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /** Cookie xóa refresh token: cùng thuộc tính với {@link #refreshCookie} nhưng giá trị rỗng và {@code Max-Age=0}. */
    private ResponseCookie clearedRefreshCookie() {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(props.security().refreshCookieSecure())
                .sameSite("Lax")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(0)
                .build();
    }

    /**
     * Cookie refresh token: {@code HttpOnly}, {@code SameSite=Lax}, {@code Path} giới hạn, {@code Max-Age} theo thời hạn
     * của token; cờ {@code Secure} bật bằng cấu hình (tắt ở local HTTP, bật khi có HTTPS). Không đặt {@code Domain}.
     */
    private ResponseCookie refreshCookie(LoginResult result) {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, result.refreshToken())
                .httpOnly(true)
                .secure(props.security().refreshCookieSecure())
                .sameSite("Lax")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(result.refreshTokenLifetime())
                .build();
    }

    /** Thông tin client từ request: IP là {@code getRemoteAddr()} (không tin {@code X-Forwarded-For}), user-agent, mã tương quan. */
    private static ClientContext clientOf(HttpServletRequest http) {
        String clientMessageId = (String) http.getAttribute(CorrelationKeys.CLIENT_MESSAGE_ID_ATTRIBUTE);
        return new ClientContext(http.getRemoteAddr(), http.getHeader("User-Agent"), clientMessageId);
    }
}
