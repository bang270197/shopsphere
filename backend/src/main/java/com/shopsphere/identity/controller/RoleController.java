package com.shopsphere.identity.controller;

import com.shopsphere.common.api.ApiResponse;
import com.shopsphere.common.api.ApiVersion;
import com.shopsphere.common.api.BaseController;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.service.RoleListService;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Quản lý vai trò cho ADMIN, hiện chỉ có danh sách (ticket 0043, ADR 0029). Đường dẫn khai báo không có tiền tố;
 * {@code ApiPrefixConfig} thêm {@code /api/v1}. Controller chỉ nhận request và gọi service (ADR 0010).
 */
@RestController
@ApiVersion(1)
@RequestMapping("/roles")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleController extends BaseController {

    RoleListService roleListService;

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
}
