package com.shopsphere.common.config;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

/**
 * Từ chối khởi động ở mọi profile trừ {@code dev} và {@code test} khi {@code CAPTCHA_HMAC_SECRET} thiếu, rỗng hoặc ngắn
 * hơn 32 byte UTF-8 (ADR 0023 điểm 6): dev/test được để trống (secret ngẫu nhiên mỗi lần khởi động), môi trường thật
 * phải đặt để HMAC ổn định và không đoán được. Thông báo chỉ nêu tên biến và độ dài, không in giá trị.
 */
public class CaptchaSecretGuard implements EnvironmentPostProcessor, Ordered {

    /** Độ dài tối thiểu của secret, tính bằng byte. */
    public static final int MIN_SECRET_BYTES = 32;

    /** {@inheritDoc} */
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.acceptsProfiles(Profiles.of("dev", "test"))) {
            return;
        }
        String secret = environment.getProperty("app.captcha.hmac-secret");
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("Refusing to start: CAPTCHA_HMAC_SECRET is missing (need at least "
                    + MIN_SECRET_BYTES + " bytes)");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("Refusing to start: CAPTCHA_HMAC_SECRET is shorter than "
                    + MIN_SECRET_BYTES + " bytes");
        }
    }

    /** Chạy cùng nhóm với các guard khác, sau khi cấu hình đã nạp xong. */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
