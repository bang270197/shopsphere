package com.shopsphere.identity.dto;

/**
 * Thông tin về client gọi API, lấy từ HTTP request để ghi nhật ký bảo mật. {@code ipAddress} là địa chỉ socket
 * ({@code getRemoteAddr()}); chưa tin {@code X-Forwarded-For} vì chưa có cấu hình proxy tin cậy. Cả ba có thể null.
 *
 * @param ipAddress       địa chỉ IP của kết nối
 * @param userAgent       giá trị header {@code User-Agent} (chưa cắt)
 * @param clientMessageId {@code clientMessageId} của request do bộ lọc đặt (ADR 0018, Phase 3): luôn là giá
 *                        trị client hợp lệ {@code <tiền tố>-<yyyyMMddHHmmssSSS>} với request {@code /api/**}; chỉ null khi ngữ cảnh dựng ngoài request (test). Chỉ dùng để tra log
 *                        và ghi audit, không phải danh tính.
 */
public record ClientContext(String ipAddress, String userAgent, String clientMessageId) {

    /** Dựng ngữ cảnh khi không có {@code clientMessageId}. */
    public ClientContext(String ipAddress, String userAgent) {
        this(ipAddress, userAgent, null);
    }
}
