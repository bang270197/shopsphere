package com.shopsphere.identity.dto;

/**
 * Dữ liệu trả về khi đăng nhập thành công (nằm trong {@code data} của {@code ApiResponse}). Refresh token <b>không</b>
 * có ở đây: nó chỉ đi qua cookie HttpOnly (ADR 0019 điểm 1).
 *
 * @param accessToken JWT access token (HS256)
 * @param tokenType   luôn {@value #BEARER}
 * @param expiresIn   thời hạn access token tính bằng giây (15 phút = 900)
 * @param user        thông tin người dùng vừa đăng nhập
 */
public record LoginResponse(String accessToken, String tokenType, long expiresIn, LoginUserResponse user) {

    /** Giá trị {@code tokenType} của hợp đồng. */
    public static final String BEARER = "Bearer";
}
