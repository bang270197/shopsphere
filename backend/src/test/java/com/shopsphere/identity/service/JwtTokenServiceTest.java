package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.common.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Unit test {@link JwtTokenService} (ticket 0031, việc 3): chữ ký HS256, claims, thời hạn lấy từ cấu hình, jti duy nhất,
 * chống giả mạo. Dùng đồng hồ cố định (không {@code sleep}). Ánh xạ TC-28, TC-29, TC-35.
 */
class JwtTokenServiceTest {

    private static final String SECRET = "unit-test-secret-0123456789-abcdefghij";
    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00.789Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    /** Dựng service với secret và số phút cho trước. */
    private static JwtTokenService service(String secret, int minutes) {
        return new JwtTokenService(new AppProperties(
                new AppProperties.Jwt(secret, "shopsphere", "shopsphere-api", minutes), null, null, null), CLOCK);
    }

    /** Bộ giải mã HS256 độc lập (không dùng code của service) để kiểm chữ ký, issuer và hạn. */
    private static NimbusJwtDecoder decoder(String secret) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withSecretKey(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build();
        // Kiểm hạn theo đồng hồ cố định của test (không theo giờ thật), nếu không test hỏng khi giờ thật qua NOW + hạn token.
        JwtTimestampValidator timestamp = new JwtTimestampValidator(java.time.Duration.ZERO);
        timestamp.setClock(CLOCK);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtIssuerValidator("shopsphere"), timestamp));
        return decoder;
    }

    /** TC-28: claims đủ và đúng, exp - iat = 900 giây, iat cắt về giây, header HS256 kiểu JWT. */
    @Test
    void issuesSignedTokenWithContractClaims() {
        UUID userId = UUID.randomUUID();
        JwtTokenService.AccessToken token = service(SECRET, 15).issue(userId, List.of("CUSTOMER"),
                List.of("order:create", "product:read"));

        assertThat(token.expiresInSeconds()).isEqualTo(900);
        Jwt jwt = decoder(SECRET).decode(token.value());
        assertThat(jwt.getHeaders()).containsEntry("alg", "HS256").containsEntry("typ", "JWT");
        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("shopsphere");
        assertThat(jwt.getAudience()).containsExactly("shopsphere-api");
        assertThat(jwt.getId()).isNotBlank();
        assertThat(jwt.getIssuedAt()).isEqualTo(Instant.parse("2026-12-24T10:00:00Z"));
        assertThat(jwt.getExpiresAt()).isEqualTo(Instant.parse("2026-12-24T10:15:00Z"));
        assertThat(jwt.<List<String>>getClaim("roles")).containsExactly("CUSTOMER");
        assertThat(jwt.<List<String>>getClaim("perms")).containsExactly("order:create", "product:read");
    }

    /** Claims không có dữ liệu nhạy cảm hay thừa: chỉ đúng tập claim của hợp đồng. */
    @Test
    void containsOnlyContractClaims() {
        Jwt jwt = decoder(SECRET).decode(service(SECRET, 15).issue(UUID.randomUUID(), List.of("ADMIN"), List.of("role:manage")).value());
        assertThat(jwt.getClaims().keySet()).containsExactlyInAnyOrder("sub", "iss", "aud", "iat", "exp", "jti", "roles",
                "perms");
    }

    /** Thời hạn lấy từ cấu hình, không hard-code: 30 phút cho exp - iat = 1800 và expiresIn = 1800. */
    @Test
    void lifetimeComesFromConfiguration() {
        JwtTokenService.AccessToken token = service(SECRET, 30).issue(UUID.randomUUID(), List.of(), List.of());
        Jwt jwt = decoder(SECRET).decode(token.value());
        assertThat(token.expiresInSeconds()).isEqualTo(1800);
        assertThat(jwt.getExpiresAt().getEpochSecond() - jwt.getIssuedAt().getEpochSecond()).isEqualTo(1800);
        assertThat(jwt.<List<String>>getClaim("roles")).isEmpty();
        assertThat(jwt.<List<String>>getClaim("perms")).isEmpty();
    }

    /** TC-28: mỗi token có jti riêng (hai lần phát cùng người, cùng thời điểm vẫn khác nhau). */
    @Test
    void jtiIsUniquePerToken() {
        JwtTokenService service = service(SECRET, 15);
        UUID userId = UUID.randomUUID();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            ids.add(decoder(SECRET).decode(service.issue(userId, List.of("CUSTOMER"), List.of()).value()).getId());
        }
        assertThat(ids).hasSize(50);
    }

    /** Token ký bằng khóa khác, hoặc bị sửa payload, không qua được kiểm chữ ký. */
    @Test
    void tamperedOrForeignTokensAreRejected() {
        String token = service(SECRET, 15).issue(UUID.randomUUID(), List.of("CUSTOMER"), List.of()).value();
        assertThatThrownBy(() -> decoder("another-secret-0123456789-abcdefghijkl").decode(token))
                .isInstanceOf(JwtException.class);

        String[] parts = token.split("\\.");
        String forgedPayload = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"sub\":\"x\",\"roles\":[\"ADMIN\"]}".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> decoder(SECRET).decode(parts[0] + "." + forgedPayload + "." + parts[2]))
                .isInstanceOf(JwtException.class);
    }

    /** Token hết hạn bị bộ kiểm hạn từ chối (đo bằng đồng hồ của bộ kiểm, không đợi thật). */
    @Test
    void expiredTokenIsRejectedByTimestampValidator() {
        String token = service(SECRET, 15).issue(UUID.randomUUID(), List.of(), List.of()).value();
        Jwt jwt = decoder(SECRET).decode(token);
        JwtTimestampValidator later = new JwtTimestampValidator(java.time.Duration.ZERO);
        later.setClock(Clock.fixed(NOW.plusSeconds(901), ZoneOffset.UTC));
        assertThat(later.validate(jwt).hasErrors()).isTrue();
        later.setClock(Clock.fixed(NOW.plusSeconds(899), ZoneOffset.UTC));
        assertThat(later.validate(jwt).hasErrors()).isFalse();
    }

    /** TC-35: secret ngắn hơn 32 byte làm service không khởi tạo được (lớp bảo vệ thứ hai ngoài {@code JwtSecretGuard}). */
    @Test
    void shortSecretFailsConstruction() {
        assertThatThrownBy(() -> service("too-short", 15)).isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("too-short");
        assertThatThrownBy(() -> service(null, 15)).isInstanceOf(IllegalStateException.class);
    }
}
