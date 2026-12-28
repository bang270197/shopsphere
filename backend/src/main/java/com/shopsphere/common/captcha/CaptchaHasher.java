package com.shopsphere.common.captcha;

import com.shopsphere.common.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Băm đáp án CAPTCHA bằng HMAC-SHA256 với secret phía server (ADR 0023 điểm 6). Thông điệp được băm là
 * {@code captchaId + ":" + đáp án chuẩn hóa}, nên cùng một đáp án ở hai challenge cho hai HMAC khác nhau. Chuẩn hóa: bỏ
 * khoảng trắng hai đầu và đổi thành chữ hoa (không phân biệt hoa/thường). So sánh bằng thời gian hằng. Secret trống (chỉ
 * dev/test, xem {@code CaptchaSecretGuard}) thì dùng khóa ngẫu nhiên mỗi lần khởi động. Không bao giờ log secret hay HMAC.
 */
@Component
public class CaptchaHasher {

    private static final String ALGORITHM = "HmacSHA256";

    /** Đáp án dài hơn mức này không thể đúng, từ chối sớm để không băm dữ liệu tùy ý từ client. */
    private static final int MAX_ANSWER_LENGTH = 64;

    private final SecretKeySpec key;

    /** Dựng khóa từ {@code app.captcha.hmac-secret}, hoặc 32 byte ngẫu nhiên khi trống. */
    public CaptchaHasher(AppProperties props) {
        String secret = props.captcha().hmacSecret();
        byte[] material;
        if (secret == null || secret.isBlank()) {
            material = new byte[32];
            new SecureRandom().nextBytes(material);
        } else {
            material = secret.getBytes(StandardCharsets.UTF_8);
        }
        this.key = new SecretKeySpec(material, ALGORITHM);
    }

    /** Chuẩn hóa đáp án: bỏ khoảng trắng hai đầu, chữ hoa. */
    static String normalize(String answer) {
        return answer.strip().toUpperCase(Locale.ROOT);
    }

    /** HMAC-SHA256 (32 byte) của đáp án đã chuẩn hóa, gắn với {@code id}. */
    public byte[] hash(UUID id, String answer) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return mac.doFinal((id + ":" + normalize(answer)).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Không tính được HMAC của CAPTCHA", e);
        }
    }

    /** So {@code expected} với HMAC của {@code answer} bằng thời gian hằng; đáp án quá dài luôn không khớp. */
    public boolean matches(byte[] expected, UUID id, String answer) {
        if (answer.strip().length() > MAX_ANSWER_LENGTH) {
            return false;
        }
        return MessageDigest.isEqual(expected, hash(id, answer));
    }
}
