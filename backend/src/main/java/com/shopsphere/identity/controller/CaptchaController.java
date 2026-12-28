package com.shopsphere.identity.controller;

import com.shopsphere.common.api.ApiResponse;
import com.shopsphere.common.api.ApiVersion;
import com.shopsphere.common.api.BaseController;
import com.shopsphere.identity.dto.CaptchaResponse;
import com.shopsphere.identity.service.CaptchaService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sinh CAPTCHA công khai (ticket 0035, ADR 0023). Không đọc body, không có tham số từ client; mỗi request hợp lệ tạo một
 * challenge mới. Response không bao giờ được cache. Đường dẫn khai báo không có tiền tố; {@code ApiPrefixConfig} thêm
 * {@code /api/v1}.
 */
@RestController
@ApiVersion(1)
@RequestMapping("/auth")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class CaptchaController extends BaseController {

    CaptchaService captchaService;

    /**
     * Tạo CAPTCHA mới: {@code 200} với {@code captchaId}, ảnh PNG Base64 và {@code expiresIn}, kèm header chống cache.
     * Lỗi lưu → 503 do service quyết định (không trả ảnh).
     */
    @PostMapping("/captcha")
    public ResponseEntity<ApiResponse<CaptchaResponse>> generate() {
        CaptchaResponse data = captchaService.generate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, must-revalidate")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.EXPIRES, "0")
                .body(success(data).getBody());
    }
}
