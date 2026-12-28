package com.shopsphere.common.captcha;

import java.time.Instant;
import java.util.UUID;

/**
 * Một challenge CAPTCHA đang chờ xác thực. Chỉ giữ HMAC của đáp án, không bao giờ giữ đáp án thật; {@code expiresAt} là
 * nguồn đúng về hiệu lực (client không quyết định).
 *
 * @param id         định danh challenge
 * @param answerHmac HMAC-SHA256 (32 byte) của đáp án đã chuẩn hóa, gắn với {@code id}
 * @param expiresAt  thời điểm hết hạn; tại đúng mốc này coi là đã hết hạn
 */
public record CaptchaChallenge(UUID id, byte[] answerHmac, Instant expiresAt) {

    /** Không in HMAC (tránh lộ vào log) cũng không in địa chỉ mảng. */
    @Override
    public String toString() {
        return "CaptchaChallenge[id=" + id + ", expiresAt=" + expiresAt + "]";
    }
}
