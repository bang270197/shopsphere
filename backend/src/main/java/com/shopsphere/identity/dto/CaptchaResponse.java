package com.shopsphere.identity.dto;

import java.util.UUID;

/**
 * Dữ liệu trả về của {@code POST /api/v1/auth/captcha} (ticket 0035, ADR 0023). Không bao giờ chứa đáp án.
 *
 * @param captchaId định danh challenge (UUID ngẫu nhiên), client gửi lại khi đăng nhập
 * @param image     ảnh PNG dạng Data URI Base64 ({@code data:image/png;base64,...})
 * @param expiresIn thời gian hiệu lực còn lại tính từ lúc sinh (giây); server mới là nguồn đúng về hạn
 */
public record CaptchaResponse(UUID captchaId, String image, int expiresIn) {

    /** Tiền tố của Data URI ảnh PNG Base64. */
    public static final String DATA_URI_PREFIX = "data:image/png;base64,";

    /** Không in ảnh Base64 (rất dài) ra log. */
    @Override
    public String toString() {
        return "CaptchaResponse[captchaId=" + captchaId + ", expiresIn=" + expiresIn + "]";
    }
}
