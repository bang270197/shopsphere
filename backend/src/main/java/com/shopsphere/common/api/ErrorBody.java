package com.shopsphere.common.api;

import java.util.Map;

/**
 * Phần {@code error} của body lỗi: mã, thông điệp tiếng Việt và {@code details} (trường → thông điệp).
 * {@code details} luôn là object, rỗng mặc định.
 */
public record ErrorBody(String code, String message, Map<String, String> details) {

    /** Chuẩn hóa {@code details} thành bản sao bất biến, không bao giờ {@code null}. */
    public ErrorBody {
        details = details == null ? Map.of() : Map.copyOf(details);
    }
}
