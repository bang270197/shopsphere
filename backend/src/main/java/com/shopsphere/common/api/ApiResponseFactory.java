package com.shopsphere.common.api;

import com.shopsphere.common.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Component;

/**
 * Dựng {@link ApiResponse} với {@code timestamp} lấy từ {@link Clock} được inject, nhờ vậy test thay được đồng hồ.
 * Controller và các điểm chặn (security, advice) dùng bean này thay vì tự gọi {@code Instant.now()}.
 */
@Component
@RequiredArgsConstructor
@FieldDefaults(level = lombok.AccessLevel.PRIVATE, makeFinal = true)
public class ApiResponseFactory {

    Clock clock;

    /** Response thành công bao {@code data}. */
    public <T> ApiResponse<T> success(T data) {
        return ApiResponse.success(data, now());
    }

    /** Response lỗi không có chi tiết. */
    public ApiResponse<Void> failure(ErrorCode errorCode) {
        return ApiResponse.failure(errorCode, Map.of(), now());
    }

    /** Response lỗi kèm chi tiết theo trường. */
    public ApiResponse<Void> failure(ErrorCode errorCode, Map<String, String> details) {
        return ApiResponse.failure(errorCode, details, now());
    }

    /** Thời điểm hiện tại theo đồng hồ, cắt về mili-giây cho gọn. */
    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
    }
}
