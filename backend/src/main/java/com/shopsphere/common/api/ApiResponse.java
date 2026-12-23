package com.shopsphere.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.shopsphere.common.error.ErrorCode;
import java.time.Instant;
import java.util.Map;

/**
 * Dạng bao chung cho mọi response (ADR 0015). Thành công: {@code {success:true, data, timestamp}}; lỗi:
 * {@code {success:false, error:{code,message,details}, timestamp}}. Khóa {@code null} không xuất hiện trong JSON
 * ({@code data} vắng khi lỗi, {@code error} vắng khi thành công). {@code timestamp} là UTC, ISO-8601 có hậu tố {@code Z}.
 *
 * @param <T> kiểu dữ liệu của {@code data}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, T data, ErrorBody error, Instant timestamp) {

    /** Dựng response thành công tại thời điểm cho trước. */
    public static <T> ApiResponse<T> success(T data, Instant timestamp) {
        return new ApiResponse<>(true, data, null, timestamp);
    }

    /** Dựng response lỗi từ {@link ErrorCode} và chi tiết theo trường (có thể {@code null}) tại thời điểm cho trước. */
    public static ApiResponse<Void> failure(ErrorCode errorCode, Map<String, String> details, Instant timestamp) {
        return new ApiResponse<>(false, null, new ErrorBody(errorCode.getCode(), errorCode.getMessage(), details),
                timestamp);
    }
}
