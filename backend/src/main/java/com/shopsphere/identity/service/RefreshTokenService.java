package com.shopsphere.identity.service;

import com.shopsphere.common.config.AppProperties;
import com.shopsphere.identity.domain.RefreshToken;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;

/**
 * Phát refresh token (ADR 0013, ADR 0019 điểm 6): chuỗi ngẫu nhiên 256 bit từ {@link SecureRandom} (base64url không
 * đệm, 43 ký tự, an toàn cho cookie), chỉ lưu bản băm SHA-256 (hex 64 ký tự) vào {@code refresh_tokens}; mỗi lần đăng
 * nhập mở một {@code family_id} mới. Không có {@code @Transactional} riêng: chạy trong transaction của {@link LoginWriter}
 * để token chỉ tồn tại khi đăng nhập được ghi thành công. Việc xoay vòng/làm mới thuộc lát sau.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RefreshTokenService {

    /** Số byte ngẫu nhiên của refresh token (256 bit). */
    private static final int TOKEN_BYTES = 32;

    RefreshTokenRepository repository;
    Clock clock;
    AppProperties props;
    SecureRandom random = new SecureRandom();

    /**
     * Kết quả phát token.
     *
     * @param rawToken  chuỗi thô gửi cho client qua cookie; không lưu ở đâu cả
     * @param expiresAt mốc hết hạn đã lưu
     * @param lifetime  thời hạn (dùng làm {@code Max-Age} của cookie)
     */
    public record IssuedRefreshToken(String rawToken, Instant expiresAt, Duration lifetime) {

        /** Không in chuỗi thô. */
        @Override
        public String toString() {
            return "IssuedRefreshToken[expiresAt=" + expiresAt + "]";
        }
    }

    /**
     * Sinh refresh token mới cho người dùng đã xác thực, mở family mới và lưu bản băm.
     *
     * @param userId id người dùng sở hữu
     * @param client thông tin client (IP, user-agent) ghi cùng token, có thể null từng phần
     */
    public IssuedRefreshToken issue(UUID userId, ClientContext client) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Duration lifetime = Duration.ofDays(props.security().refreshTokenDays());
        Instant expiresAt = Instant.now(clock).plus(lifetime);
        repository.save(new RefreshToken(userId, UUID.randomUUID(), sha256Hex(raw), expiresAt,
                ColumnText.truncate(client.ipAddress(), ColumnText.MAX_IP_LENGTH),
                ColumnText.truncate(client.userAgent(), ColumnText.MAX_USER_AGENT_LENGTH)));
        return new IssuedRefreshToken(raw, expiresAt, lifetime);
    }

    /** SHA-256 của chuỗi (UTF-8) dạng hex thường 64 ký tự. */
    static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK thiếu SHA-256", e);
        }
    }
}
