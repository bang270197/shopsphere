package com.shopsphere.identity.dto;

/**
 * Dữ liệu trả về khi đăng xuất thành công (nằm trong {@code data} của {@code ApiResponse}, ADR 0020). Không chứa token.
 *
 * @param message         thông điệp cố định tiếng Việt
 * @param revokedSessions số phiên ({@code family_id}) thực sự bị thu hồi trong lần gọi này; gọi lại là 0
 */
public record LogoutResponse(String message, int revokedSessions) {

    /** Thông điệp thành công của hợp đồng. */
    public static final String MESSAGE = "Đăng xuất thành công";
}
