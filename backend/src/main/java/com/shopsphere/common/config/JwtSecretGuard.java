package com.shopsphere.common.config;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

/**
 * Từ chối khởi động (mọi profile trừ {@code test}) khi {@code JWT_SECRET} thiếu, rỗng hoặc ngắn hơn 32 byte UTF-8:
 * HS256 cần khóa tối thiểu 256 bit (ADR 0019 điểm 8). Chạy như {@code EnvironmentPostProcessor} để lỗi xảy ra trước
 * khi mở kết nối nào. Thông báo chỉ nêu tên biến và độ dài yêu cầu, không bao giờ in giá trị secret.
 */
public class JwtSecretGuard implements EnvironmentPostProcessor, Ordered {

    /** Độ dài tối thiểu của khóa ký, tính bằng byte. */
    public static final int MIN_SECRET_BYTES = 32;

    /** {@inheritDoc} */
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.acceptsProfiles(Profiles.of("test"))) {
            return;
        }
        String secret = environment.getProperty("app.jwt.secret");
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("Refusing to start: JWT_SECRET is missing (need at least "
                    + MIN_SECRET_BYTES + " bytes)");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("Refusing to start: JWT_SECRET is shorter than " + MIN_SECRET_BYTES
                    + " bytes");
        }
    }

    /** Chạy cùng nhóm với {@link ProductionSecretsGuard}, sau khi cấu hình đã nạp xong. */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
