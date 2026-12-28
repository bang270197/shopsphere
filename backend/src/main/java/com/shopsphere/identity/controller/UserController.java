package com.shopsphere.identity.controller;

import com.shopsphere.common.api.ApiResponse;
import com.shopsphere.common.api.ApiVersion;
import com.shopsphere.common.api.BaseController;
import com.shopsphere.common.api.PagedResponse;
import com.shopsphere.common.api.StrictIntegerEditor;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.dto.UserListItemResponse;
import com.shopsphere.identity.dto.UserListQuery;
import com.shopsphere.identity.service.UserListService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.log4j.Log4j2;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Quản lý tài khoản người dùng cho ADMIN (ticket 0038, ADR 0024). Hiện chỉ có danh sách. Đường dẫn khai báo không có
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
}
