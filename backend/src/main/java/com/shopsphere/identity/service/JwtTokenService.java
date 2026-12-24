package com.shopsphere.identity.service;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.config.JwtSecretGuard;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

/**
 * Phát access token JWT ký HS256 (ADR 0013, ADR 0019 điểm 8). Claims: {@code sub} (userId), {@code iss}, {@code aud},
 * {@code iat}, {@code exp}, {@code jti} duy nhất, {@code roles} và {@code perms}; không có dữ liệu cá nhân. Issuer,
 * audience, thời hạn và secret lấy từ cấu hình, không hard-code. Thời điểm lấy từ {@link Clock} và cắt về giây để
 * {@code exp - iat} đúng bằng thời hạn cấu hình. Việc <b>kiểm</b> token ở request khác thuộc lát sau.
 */
@Service
public class JwtTokenService {

    private final JwtEncoder encoder;
    private final Clock clock;
    private final String issuer;
    private final String audience;
    private final Duration lifetime;

    /**
     * Dựng bộ ký từ cấu hình. Ném {@link IllegalStateException} nếu secret thiếu hoặc ngắn hơn
     * {@value JwtSecretGuard#MIN_SECRET_BYTES} byte (lớp bảo vệ thứ hai, áp cả ở profile test); thông báo không in secret.
     */
    public JwtTokenService(AppProperties props, Clock clock) {
        String secret = props.jwt().secret();
        byte[] key = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < JwtSecretGuard.MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT secret thiếu hoặc ngắn hơn " + JwtSecretGuard.MIN_SECRET_BYTES + " byte");
        }
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(key, "HmacSHA256")));
        this.clock = clock;
        this.issuer = props.jwt().issuer();
        this.audience = props.jwt().audience();
        this.lifetime = Duration.ofMinutes(props.jwt().accessMinutes());
    }

    /**
     * Access token vừa phát.
     *
     * @param value            chuỗi JWT compact
     * @param expiresInSeconds thời hạn còn lại tính bằng giây (đúng bằng cấu hình)
     */
    public record AccessToken(String value, long expiresInSeconds) {

        /** Không in JWT. */
        @Override
        public String toString() {
            return "AccessToken[expiresInSeconds=" + expiresInSeconds + "]";
        }
    }

    /**
     * Phát access token cho người dùng đã xác thực.
     *
     * @param userId id người dùng ({@code sub})
     * @param roles  mã vai trò hiệu lực nạp từ DB
     * @param perms  mã quyền hiệu lực nạp từ DB
     */
    public AccessToken issue(UUID userId, List<String> roles, List<String> perms) {
        Instant issuedAt = Instant.now(clock).truncatedTo(ChronoUnit.SECONDS);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(userId.toString())
                .issuer(issuer)
                .audience(List.of(audience))
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(lifetime))
                .id(UUID.randomUUID().toString())
                .claim("roles", roles)
                .claim("perms", perms)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(token, lifetime.toSeconds());
    }
}
