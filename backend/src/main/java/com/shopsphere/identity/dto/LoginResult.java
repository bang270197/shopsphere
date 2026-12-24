package com.shopsphere.identity.dto;

import java.time.Duration;

/**
 * Kết quả nội bộ của đăng nhập thành công giữa service và controller: phần thân JSON ({@link LoginResponse}) và phần
 * đi qua cookie (refresh token thô cùng thời hạn). Refresh token thô chỉ tồn tại tới khi controller đặt cookie; không
 * bao giờ nằm trong JSON và {@code toString()} không in nó.
 *
 * @param body                 phần trả trong JSON
 * @param refreshToken         refresh token thô, chuỗi ngẫu nhiên không đoán được
 * @param refreshTokenLifetime thời hạn của refresh token (dùng làm {@code Max-Age} của cookie)
 */
public record LoginResult(LoginResponse body, String refreshToken, Duration refreshTokenLifetime) {

    /** Không in refresh token. */
    @Override
    public String toString() {
        return "LoginResult[body=<redacted>, refreshToken=<redacted>]";
    }
}
