package com.shopsphere.identity.controller;

import com.shopsphere.common.api.ApiResponse;
import com.shopsphere.common.api.ApiVersion;
import com.shopsphere.common.api.BaseController;
import com.shopsphere.common.api.PagedResponse;
import com.shopsphere.common.api.StrictIntegerEditor;
import com.shopsphere.common.api.StrictUuid;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.UpdateUserRequest;
import com.shopsphere.identity.dto.UserDeleteResponse;
import com.shopsphere.identity.dto.UserDetailResponse;
import com.shopsphere.identity.dto.UserListItemResponse;
import com.shopsphere.identity.dto.UserListQuery;
import com.shopsphere.identity.dto.UserUpdateResponse;
import com.shopsphere.identity.service.UserDeleteService;
import com.shopsphere.identity.service.UserDetailService;
import com.shopsphere.identity.service.UserListService;
import com.shopsphere.identity.service.UserUpdateService;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Quản lý tài khoản người dùng cho ADMIN: danh sách (ticket 0038, ADR 0024), chi tiết (ticket 0039, ADR 0025) và cập nhật
 * (ticket 0040, ADR 0026; v2.0 ticket 0041, ADR 0027) và xóa mềm (ticket 0042, ADR 0028). Đường dẫn khai báo không có
 * tiền tố; {@code ApiPrefixConfig} thêm {@code /api/v1}. Controller chỉ nhận request và gọi service (ADR 0010).
 */
@Log4j2
@RestController
@ApiVersion(1)
@RequestMapping("/users")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserController extends BaseController {

    UserListService userListService;
    UserDetailService userDetailService;
    UserUpdateService userUpdateService;
    UserDeleteService userDeleteService;
    ObjectMapper objectMapper;

    /** page/size chỉ nhận số thập phân ASCII (không {@code 0x1}, {@code +1}); sai thì 400 VALIDATION_ERROR (ticket 0038). */
    @InitBinder
    void strictIntegers(WebDataBinder binder) {
        binder.registerCustomEditor(Integer.class, new StrictIntegerEditor());
    }

    /**
     * Danh sách user có phân trang, tìm theo username/email, lọc status và role. Cần access token Bearer có quyền
     * {@code user:read} (kiểm ở {@code SecurityConfig} bằng claim {@code perms}); thiếu quyền → 403. Tham số sai →
     * {@code 400 VALIDATION_ERROR}. Phản hồi chứa dữ liệu cá nhân nên luôn {@code Cache-Control: no-store}. Người gọi
     * lấy từ {@code sub} (không từ query) và được đặt vào MDC trước khi gọi service, dọn trong {@code finally}.
     */
    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<UserListItemResponse>>> list(@Valid UserListQuery query,
            @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            PagedResponse<UserListItemResponse> data = userListService.list(query);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /**
     * Chi tiết một user theo id trên đường dẫn. Cần access token Bearer có quyền {@code user:read} (kiểm ở
     * {@code SecurityConfig} bằng claim {@code perms}; thiếu quyền → 403 trước cả việc kiểm {@code id}, nên người không có
     * quyền không dò được sự tồn tại của user). {@code id} nhận dưới dạng chuỗi rồi đọc chặt bằng {@link StrictUuid}: sai
     * dạng → {@code 400 INVALID_UUID} (không echo giá trị); không có hoặc đã xóa mềm → {@code 404 USER_NOT_FOUND};
     * {@code LOCKED}/{@code DISABLED} vẫn {@code 200}. Phản hồi chứa dữ liệu cá nhân nên luôn {@code Cache-Control: no-store}.
     * Người gọi lấy từ {@code sub} (không từ client) và được đặt vào MDC trước khi xử lý, dọn trong {@code finally}.
     */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<UserDetailResponse>> getById(@PathVariable("id") String id,
            @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            UserDetailResponse data = userDetailService.getById(StrictUuid.parse(id));
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /**
     * Cập nhật {@code username}, {@code email}, {@code status} của một user (PATCH: trường vắng giữ nguyên). Cần access token
     * Bearer có quyền {@code user:update} (kiểm ở {@code SecurityConfig} bằng claim {@code perms}, độc lập với {@code user:read};
     * thiếu quyền → 403 trước cả kiểm {@code id} và body; không kiểm thêm role ADMIN, ADR 0027 điểm 4). Thứ tự lỗi (ticket 0041,
     * ADR 0027 điểm 3): 401 → 403 {@code FORBIDDEN} → {@code INVALID_UUID} → {@code USER_NOT_FOUND} →
     * {@code SELF_UPDATE_NOT_ALLOWED} → body ({@code INVALID_REQUEST}, {@code UNSUPPORTED_FIELD}, {@code VALIDATION_ERROR}) →
     * trùng ({@code 409}) → {@code LAST_ACTIVE_ADMIN_PROTECTED}; vì vậy body sai gửi tới chính mình hay user không tồn tại ra
     * 403/404, không phải 400. Body đọc dưới dạng byte thô để tự phân biệt vắng/{@code null}/rỗng
     * ({@link UpdateUserRequest#parse}); {@code Content-Type} khác JSON → 415. Phản hồi là kết quả gọn
     * {@link UserUpdateResponse} (không phải chi tiết user của {@code GET /users/{id}}), luôn {@code Cache-Control: no-store}.
     * Người gọi lấy từ {@code sub} (không từ client) và được đặt vào MDC trước khi xử lý, dọn trong {@code finally}.
     */
    @PatchMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<UserUpdateResponse>> update(@PathVariable("id") String id,
            @RequestBody(required = false) byte[] body, @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId,
            HttpServletRequest http) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            UUID targetId = StrictUuid.parse(id);
            // ADR 0027 điểm 3: 404 rồi tự cập nhật (403) đến trước việc đọc/validate body.
            userUpdateService.requireUpdatable(userId, targetId);
            UpdateUserRequest request = UpdateUserRequest.parse(body, objectMapper);
            UserUpdateResponse data = userUpdateService.update(userId, targetId, request, clientOf(http));
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /**
     * Xóa mềm một user theo id (không có body; body nếu client gửi kèm bị bỏ qua, không đọc, không echo). Cần access token Bearer
     * có quyền {@code user:delete} (kiểm ở {@code SecurityConfig} bằng claim {@code perms}, độc lập với {@code user:read} và
     * {@code user:update}; thiếu quyền → 403 trước cả kiểm {@code id}; không kiểm thêm role ADMIN, ADR 0028 điểm 3). Thứ tự lỗi
     * (ADR 0028 điểm 4): 401 → 403 {@code FORBIDDEN} → {@code INVALID_UUID} → {@code USER_NOT_FOUND} →
     * {@code SELF_DELETE_NOT_ALLOWED} → (transaction) {@code LAST_ACTIVE_ADMIN_PROTECTED}. Phản hồi là kết quả gọn
     * {@link UserDeleteResponse} (không có username/email), luôn {@code Cache-Control: no-store}. Người gọi lấy từ {@code sub}
     * (không từ client) và được đặt vào MDC trước khi xử lý, dọn trong {@code finally}.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<UserDeleteResponse>> delete(@PathVariable("id") String id,
            @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId, HttpServletRequest http) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            UUID targetId = StrictUuid.parse(id);
            userDeleteService.requireDeletable(userId, targetId);
            UserDeleteResponse data = userDeleteService.delete(userId, targetId, clientOf(http));
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /** Thông tin client cho nhật ký bảo mật: địa chỉ socket, User-Agent và {@code clientMessageId} do bộ lọc đặt. */
    private static ClientContext clientOf(HttpServletRequest http) {
        String clientMessageId = (String) http.getAttribute(CorrelationKeys.CLIENT_MESSAGE_ID_ATTRIBUTE);
        return new ClientContext(http.getRemoteAddr(), http.getHeader("User-Agent"), clientMessageId);
    }
}
