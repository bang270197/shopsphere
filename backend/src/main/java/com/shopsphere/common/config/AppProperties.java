package com.shopsphere.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cấu hình ứng dụng, bind từ {@code application.yml} và biến môi trường. */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Security security) {

    /** Giá trị mặc định của strength BCrypt khi không cấu hình. */
    public static final int DEFAULT_BCRYPT_STRENGTH = 10;

    /** Nếu thiếu cấu hình {@code app.security} thì dùng mặc định. */
    public AppProperties {
        security = security == null ? new Security(DEFAULT_BCRYPT_STRENGTH) : security;
    }

    /** Cấu hình bảo mật chung; {@code bcryptStrength} là cost của BCrypt (profile test dùng 4 cho nhanh). */
    public record Security(int bcryptStrength) {
    }

    /** Cấu hình JWT (secret lấy từ biến môi trường, thời hạn tính bằng phút). */
    public record Jwt(String secret, int expirationMinutes) {
    }

    /** Cấu hình CORS: danh sách origin được phép. */
    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }
}
