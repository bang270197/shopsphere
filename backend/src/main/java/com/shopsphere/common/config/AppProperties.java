package com.shopsphere.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Cấu hình ứng dụng, bind từ {@code application.yml} và biến môi trường. */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Security security) {

    /** Giá trị mặc định của strength BCrypt khi không cấu hình. */
    public static final int DEFAULT_BCRYPT_STRENGTH = 10;

    /** Mặc định số lần đăng nhập sai liên tiếp trước khi khóa (ADR 0019 điểm 2). */
    public static final int DEFAULT_MAX_FAILED_ATTEMPTS = 5;

    /** Mặc định thời gian khóa tài khoản, tính bằng phút (ADR 0019 điểm 2). */
    public static final int DEFAULT_LOCK_DURATION_MINUTES = 15;

    /** Mặc định thời hạn refresh token, tính bằng ngày (ADR 0019 điểm 6). */
    public static final int DEFAULT_REFRESH_TOKEN_DAYS = 7;

    /** Nếu thiếu cấu hình {@code app.security} thì dùng mặc định. */
    public AppProperties {
        security = security == null ? new Security(DEFAULT_BCRYPT_STRENGTH, DEFAULT_MAX_FAILED_ATTEMPTS,
                DEFAULT_LOCK_DURATION_MINUTES, DEFAULT_REFRESH_TOKEN_DAYS, false) : security;
    }

    /**
     * Cấu hình bảo mật chung.
     *
     * @param bcryptStrength        cost của BCrypt (profile test dùng 4 cho nhanh)
     * @param maxFailedAttempts     số lần sai liên tiếp thì khóa tài khoản
     * @param lockDurationMinutes   thời gian khóa (phút)
     * @param refreshTokenDays      thời hạn refresh token và cookie (ngày)
     * @param refreshCookieSecure   bật cờ {@code Secure} cho cookie refresh token (bật khi có HTTPS)
     */
    public record Security(
            @DefaultValue("" + DEFAULT_BCRYPT_STRENGTH) int bcryptStrength,
            @DefaultValue("" + DEFAULT_MAX_FAILED_ATTEMPTS) int maxFailedAttempts,
            @DefaultValue("" + DEFAULT_LOCK_DURATION_MINUTES) int lockDurationMinutes,
            @DefaultValue("" + DEFAULT_REFRESH_TOKEN_DAYS) int refreshTokenDays,
            @DefaultValue("false") boolean refreshCookieSecure) {
    }

    /**
     * Cấu hình JWT (ADR 0019 điểm 8).
     *
     * @param secret        khóa ký HS256 lấy từ biến môi trường, tối thiểu 32 byte (kiểm bởi {@code JwtSecretGuard})
     * @param issuer        giá trị claim {@code iss}
     * @param audience      giá trị claim {@code aud}
     * @param accessMinutes thời hạn access token (phút)
     */
    public record Jwt(String secret, @DefaultValue("shopsphere") String issuer,
            @DefaultValue("shopsphere-api") String audience, @DefaultValue("15") int accessMinutes) {
    }

    /** Cấu hình CORS: danh sách origin được phép. */
    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }
}
