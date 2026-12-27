package com.shopsphere.identity.dto;

import java.time.Instant;

/**
 * Dữ liệu trả về khi đổi mật khẩu thành công (nằm trong {@code data} của {@code ApiResponse}, ADR 0022). Không chứa token,
 * mật khẩu hay bản băm; không cấp token mới.
 *
 * @param message         thông điệp cố định tiếng Việt
 * @param passwordChangedAt thời điểm đổi mật khẩu (cùng giá trị ghi vào {@code users.password_changed_at})
 * @param revokedSessions số phiên ({@code family_id}) thực sự bị thu hồi trong lần gọi này; 0 nếu không còn phiên nào
 */
public record ChangePasswordResponse(String message, Instant passwordChangedAt, int revokedSessions) {

    /** Thông điệp thành công của hợp đồng. */
    public static final String MESSAGE = "Đổi mật khẩu thành công";
}
