package com.shopsphere.common.error;

import java.util.Map;
import lombok.Getter;

/**
 * Ngoại lệ nghiệp vụ mang một {@link ErrorCode}; {@link GlobalExceptionHandler} đổi nó thành body lỗi.
 * Thông điệp lấy từ {@link ErrorCode}, {@code details} (trường → thông điệp) là tùy chọn.
 */
@Getter
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;

    /** Chi tiết theo trường; mặc định rỗng, bất biến. Không đưa giá trị người dùng đã nhập vào đây. */
    private final transient Map<String, String> details;

    /** Tạo lỗi không kèm chi tiết. */
    public ApiException(ErrorCode errorCode) {
        this(errorCode, Map.of());
    }

    /** Tạo lỗi kèm chi tiết theo trường ({@code null} được coi là rỗng). */
    public ApiException(ErrorCode errorCode, Map<String, String> details) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
        this.details = details == null ? Map.of() : Map.copyOf(details);
    }
}
