package com.shopsphere.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.api.ApiResponse;
import com.shopsphere.common.api.ApiVersion;
import com.shopsphere.common.api.BaseController;
import com.shopsphere.common.api.StrictUuid;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.CreateRoleRequest;
import com.shopsphere.identity.dto.DeleteRoleResponse;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.dto.UpdateRoleRequest;
import com.shopsphere.identity.service.RoleCreateService;
import com.shopsphere.identity.service.RoleDeleteService;
import com.shopsphere.identity.service.RoleListService;
import com.shopsphere.identity.service.RoleUpdateService;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Quản lý vai trò cho ADMIN: danh sách (ticket 0043, ADR 0029) tạo vai trò tùy chỉnh (ticket 0044, ADR 0030) sửa vai trò tùy chỉnh (ticket 0045, ADR 0031) và xóa mềm vai trò tùy chỉnh (ticket 0046, ADR 0032). Đường dẫn khai báo không có tiền tố;
 * {@code ApiPrefixConfig} thêm {@code /api/v1}. Controller chỉ nhận request và gọi service (ADR 0010).
 */
@RestController
@ApiVersion(1)
@RequestMapping("/roles")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleController extends BaseController {

    RoleListService roleListService;
    RoleCreateService roleCreateService;
    RoleUpdateService roleUpdateService;
    RoleDeleteService roleDeleteService;
    ObjectMapper objectMapper;

    /**
     * Danh sách toàn bộ vai trò chưa xóa mềm (system và custom), không phân trang, không lọc; query string bị bỏ qua. Cần
     * access token Bearer có quyền {@code role:read} (kiểm ở {@code SecurityConfig} bằng claim {@code perms}); thiếu quyền → 403.
     * Không có vai trò nào thì {@code data} là mảng rỗng (200, không 404). Luôn {@code Cache-Control: no-store}. Người gọi lấy
     * từ {@code sub} và được đặt vào MDC trước khi gọi service, dọn trong {@code finally}.
     */
    @GetMapping
    public ResponseEntity<ApiResponse<List<RoleResponse>>> list(
            @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            List<RoleResponse> data = roleListService.list();
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /**
     * Tạo vai trò tùy chỉnh ({@code is_system = false}, {@code is_assignable = true}, chưa có quyền). Cần access token Bearer có quyền
     * {@code role:manage} (kiểm ở {@code SecurityConfig} bằng claim {@code perms}, độc lập với {@code role:read}; không kiểm thêm role
     * ADMIN, ADR 0030 điểm 3). Thứ tự lỗi (ADR 0030 điểm 4): 400 {@code CLIENT_MESSAGE_ID_INVALID} → 401 → 403 {@code FORBIDDEN} →
     * body ({@code INVALID_REQUEST}, {@code UNSUPPORTED_FIELD}, {@code VALIDATION_ERROR}) → 409 {@code ROLE_CODE_ALREADY_EXISTS}.
     * Body đọc dưới dạng byte thô để tự phân biệt các lỗi ({@link CreateRoleRequest#parse}); {@code Content-Type} khác JSON → 415.
     * Thành công: {@code 201}, {@code Location: /api/v1/roles/{id}} (chỉ là URI định danh, chưa có {@code GET /roles/{id}}),
     * {@code Cache-Control: no-store}. Người gọi lấy từ {@code sub} (không từ client) và được đặt vào MDC, dọn trong {@code finally}.
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<RoleResponse>> create(@RequestBody(required = false) byte[] body,
            @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId, HttpServletRequest http) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            CreateRoleRequest request = CreateRoleRequest.parse(body, objectMapper);
            String clientMessageId = (String) http.getAttribute(CorrelationKeys.CLIENT_MESSAGE_ID_ATTRIBUTE);
            RoleResponse data = roleCreateService.create(userId, request,
                    new ClientContext(http.getRemoteAddr(), http.getHeader("User-Agent"), clientMessageId));
            return ResponseEntity.status(HttpStatus.CREATED)
                    .location(URI.create("/api/v1/roles/" + data.id()))
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /**
     * Sửa {@code name}, {@code description}, {@code isAssignable} của một vai trò tùy chỉnh (PATCH: trường vắng giữ nguyên). Cần access
     * token Bearer có quyền {@code role:manage} (kiểm ở {@code SecurityConfig} bằng claim {@code perms}; không kiểm thêm role ADMIN,
     * ADR 0031 điểm 3). Thứ tự lỗi (ADR 0031 điểm 4, khác {@code PATCH /users}): 400 {@code CLIENT_MESSAGE_ID_INVALID} → 401 →
     * 403 {@code FORBIDDEN} → {@code INVALID_UUID} → body ({@code INVALID_REQUEST}, {@code UNSUPPORTED_FIELD},
     * {@code VALIDATION_ERROR}) → {@code ROLE_NOT_FOUND} → {@code SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED} → transaction (no-op, cập nhật
     * với khóa lạc quan, {@code ROLE_UPDATE_CONFLICT}). Body đọc dưới dạng byte thô ({@link UpdateRoleRequest#parse}); {@code Content-Type}
     * khác JSON → 415. Trả {@link RoleResponse} (không trả entity), {@code Cache-Control: no-store}. Người gọi lấy từ {@code sub}
     * (không từ client) và được đặt vào MDC, dọn trong {@code finally}.
     */
    @PatchMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<RoleResponse>> update(@PathVariable("id") String id,
            @RequestBody(required = false) byte[] body, @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId,
            HttpServletRequest http) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            UUID roleId = StrictUuid.parse(id);
            UpdateRoleRequest request = UpdateRoleRequest.parse(body, objectMapper);
            roleUpdateService.requireUpdatable(roleId);
            String clientMessageId = (String) http.getAttribute(CorrelationKeys.CLIENT_MESSAGE_ID_ATTRIBUTE);
            RoleResponse data = roleUpdateService.update(userId, roleId, request,
                    new ClientContext(http.getRemoteAddr(), http.getHeader("User-Agent"), clientMessageId));
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /**
     * Xóa mềm một vai trò tùy chỉnh. Cần access token Bearer có quyền {@code role:manage} (kiểm ở {@code SecurityConfig} bằng claim
     * {@code perms}; không kiểm thêm role ADMIN, ADR 0032 điểm 3). Thứ tự lỗi (ADR 0032 điểm 4): 400 {@code CLIENT_MESSAGE_ID_INVALID} → 401
     * → 403 {@code FORBIDDEN} → 400 {@code INVALID_UUID} → 400 {@code INVALID_REQUEST} (có bất kỳ byte nào trong body, kể cả {@code {}}) →
     * transaction: 404 {@code ROLE_NOT_FOUND} → 403 {@code SYSTEM_ROLE_DELETION_NOT_ALLOWED} → 409 {@code ROLE_IN_USE} → xóa mềm
     * ({@code ROLE_DELETE_CONFLICT} khi xung đột đồng thời xác định được). Không có body và {@code Content-Length: 0} đều hợp lệ. Trả
     * {@link DeleteRoleResponse} (không trả entity), {@code Cache-Control: no-store}. Người gọi lấy từ {@code sub} (không từ client) và
     * được đặt vào MDC, dọn trong {@code finally}.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<DeleteRoleResponse>> delete(@PathVariable("id") String id,
            @RequestBody(required = false) byte[] body, @AuthenticationPrincipal(errorOnInvalidType = true) UUID userId,
            HttpServletRequest http) {
        try {
            ThreadContext.put(CorrelationKeys.MDC_USER_ID, userId.toString());
            UUID roleId = StrictUuid.parse(id);
            if (body != null && body.length > 0) {
                throw new ApiException(ErrorCode.INVALID_REQUEST);
            }
            String clientMessageId = (String) http.getAttribute(CorrelationKeys.CLIENT_MESSAGE_ID_ATTRIBUTE);
            DeleteRoleResponse data = roleDeleteService.delete(userId, roleId,
                    new ClientContext(http.getRemoteAddr(), http.getHeader("User-Agent"), clientMessageId));
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }
}
