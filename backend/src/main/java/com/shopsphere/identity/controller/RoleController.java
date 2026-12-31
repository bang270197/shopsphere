package com.shopsphere.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.api.ApiResponse;
import com.shopsphere.common.api.ApiVersion;
import com.shopsphere.common.api.BaseController;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.CreateRoleRequest;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.service.RoleCreateService;
import com.shopsphere.identity.service.RoleListService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Quản lý vai trò cho ADMIN: danh sách (ticket 0043, ADR 0029) và tạo vai trò tùy chỉnh (ticket 0044, ADR 0030). Đường dẫn khai báo không có tiền tố;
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
}
