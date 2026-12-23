package com.shopsphere.identity.controller;

import com.shopsphere.common.api.ApiResponse;
import com.shopsphere.common.api.BaseController;
import com.shopsphere.common.logging.CorrelationKeys;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.RegisterRequest;
import com.shopsphere.identity.dto.RegisterResponse;
import com.shopsphere.identity.service.AuthRegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Các endpoint xác thực công khai của module identity. Đường dẫn khai báo không có tiền tố; {@code ApiPrefixConfig}
 * thêm {@code /api/v1}. {@code clientMessageId} hợp lệ do {@code CorrelationFilter} đặt vào thuộc tính request (ADR 0018). Controller chỉ nhận request và gọi service (ADR 0010), không có nghiệp vụ;
 * dựng response bằng method của {@link BaseController} (ADR 0016).
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthController extends BaseController {

    AuthRegistrationService registrationService;

    /**
     * Đăng ký tài khoản CUSTOMER (public). Trả {@code 201} kèm thông tin tài khoản; không đăng nhập, không token,
     * không cookie. IP lấy từ {@code getRemoteAddr()} (chưa tin {@code X-Forwarded-For}).
     */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<RegisterResponse>> register(@Valid @RequestBody RegisterRequest request,
            HttpServletRequest http) {
        String clientMessageId = (String) http.getAttribute(CorrelationKeys.CLIENT_MESSAGE_ID_ATTRIBUTE);
        ClientContext client = new ClientContext(http.getRemoteAddr(), http.getHeader("User-Agent"), clientMessageId);
        RegisterResponse data = registrationService.register(request, client);
        return created(data);
    }
}
