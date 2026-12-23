package com.shopsphere.common.api;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller CHỈ có trong {@code src/test}, dùng để chứng minh dạng bao {@link ApiResponse} và cách xử lý lỗi khi chưa
 * có endpoint nghiệp vụ nào. Đường dẫn thật là {@code /api/v1/_test/...} do {@code ApiPrefixConfig} thêm tiền tố.
 */
@RestController
@RequestMapping("/_test")
@RequiredArgsConstructor
class EnvelopeTestController {

    /** Dữ liệu mẫu có {@link Instant} để kiểm định dạng thời gian ISO-8601 UTC. */
    record Sample(String name, Instant at) {
    }

    /** Body mẫu có hai ràng buộc; message của constraint là tên một ErrorCode (conventions mục 5). */
    record Body(@NotBlank(message = "VALIDATION_ERROR") String name,
            @Size(min = 20, message = "VALIDATION_ERROR") String password) {
    }

    private final ApiResponseFactory responses;

    /** Đếm số lần handler nghiệp vụ thật sự được gọi (để chứng minh request bị từ chối không chạm tới service). */
    private final AtomicInteger invocations = new AtomicInteger();

    /** Số lần endpoint ghi {@code /validated} đã được thực thi. */
    int invocations() {
        return invocations.get();
    }

    /** Trả thành công kèm một {@link Instant} trong data. */
    @GetMapping("/ok")
    ResponseEntity<ApiResponse<Sample>> ok() {
        return ResponseEntity.ok(responses.success(new Sample("demo", Instant.parse("2026-01-02T03:04:05Z"))));
    }

    /** Trả {@link Instant} có nano giây để kiểm bộ serializer cắt về mili giây (TC-24). */
    @GetMapping("/nanos")
    ResponseEntity<ApiResponse<Sample>> nanos() {
        return ResponseEntity.ok(responses.success(new Sample("nano", Instant.parse("2026-01-02T03:04:05.123456789Z"))));
    }

    /** Ném lỗi nghiệp vụ không kèm details. */
    @GetMapping("/domain-error")
    String domainError() {
        throw new ApiException(ErrorCode.USERNAME_ALREADY_EXISTS);
    }

    /** Ném lỗi nghiệp vụ kèm details. */
    @GetMapping("/domain-error-details")
    String domainErrorWithDetails() {
        throw new ApiException(ErrorCode.PASSWORD_MISMATCH, Map.of("confirmPassword", "Không khớp"));
    }

    /** Ném ngoại lệ bất ngờ chứa chi tiết nội bộ. */
    @GetMapping("/boom")
    String boom() {
        throw new IllegalStateException("secret detail");
    }

    /** Nhận body có validation; chỉ chạy khi body hợp lệ. */
    @PostMapping("/validated")
    ResponseEntity<ApiResponse<Map<String, String>>> validated(@Valid @RequestBody Body body) {
        invocations.incrementAndGet();
        return ResponseEntity.ok(responses.success(Map.of("name", body.name())));
    }

    /** Endpoint đòi quyền mà người gọi không có. */
    @GetMapping("/secure")
    @PreAuthorize("hasAuthority('order:update')")
    String secure() {
        return "never";
    }
}
