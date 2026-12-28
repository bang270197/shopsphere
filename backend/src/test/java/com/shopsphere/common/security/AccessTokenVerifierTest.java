package com.shopsphere.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.service.JwtTokenService;
import com.shopsphere.support.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Đơn vị cho bộ kiểm access token (ticket 0032, TC-06..10, TC-25): đồng hồ cố định, token dựng bằng chính cấu hình
 * {@code app.jwt.*} hoặc bằng khóa/claims lệch có chủ đích để kiểm từng nhánh phân loại lỗi.
 */
class AccessTokenVerifierTest {

    private static final String SECRET = "unit-test-secret-0123456789-abcdefghijklmnop";
    private static final Instant NOW = Instant.parse("2026-12-25T02:00:00Z");

    private final UUID userId = UUID.randomUUID();
    private MutableClock clock;
    private AccessTokenVerifier verifier;
    private JwtTokenService issuer;

    /** Dựng verifier và bộ phát token dùng chung cấu hình và đồng hồ cố định. */
    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        clock.set(NOW);
        AppProperties props = props(SECRET, "shopsphere", "shopsphere-api");
        verifier = new AccessTokenVerifier(props, clock);
        issuer = new JwtTokenService(props, clock);
    }

    private static AppProperties props(String secret, String iss, String aud) {
        return new AppProperties(new AppProperties.Jwt(secret, iss, aud, 15), new AppProperties.Cors(List.of()), null, null);
    }

    /** JWT HS256 tự dựng với claims và khóa tùy ý. */
    private static String jwt(String secret, JwtClaimsSet.Builder claims) {
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();
    }

    /** Khung claims hợp lệ của một access token (để từng test bỏ/sửa một claim). */
    private JwtClaimsSet.Builder validClaims() {
        return JwtClaimsSet.builder().subject(userId.toString()).issuer("shopsphere").audience(List.of("shopsphere-api"))
                .issuedAt(NOW).expiresAt(NOW.plus(Duration.ofMinutes(15))).id(UUID.randomUUID().toString())
                .claim("roles", List.of("CUSTOMER")).claim("perms", List.of());
    }

    private ErrorCode codeOf(String token) {
        return ((AccessTokenException) catchThrowable(token)).getErrorCode();
    }

    private Throwable catchThrowable(String token) {
        return org.assertj.core.api.Assertions.catchThrowable(() -> verifier.verify(token));
    }

    /** Token hợp lệ cho ra đúng userId của {@code sub}. */
    @Test
    void validAccessTokenYieldsSubject() {
        assertThat(verifier.verify(issuer.issue(userId, List.of("CUSTOMER"), List.of()).value())).isEqualTo(userId);
    }

    /** TC-07: hết hạn theo đồng hồ cố định → ACCESS_TOKEN_EXPIRED; đúng tại mốc exp cũng là hết hạn. */
    @Test
    void expiredTokenIsAccessTokenExpired() {
        String token = issuer.issue(userId, List.of(), List.of()).value();
        clock.set(NOW.plus(Duration.ofMinutes(15)).minusSeconds(1));
        assertThat(verifier.verify(token)).isEqualTo(userId);
        clock.set(NOW.plus(Duration.ofMinutes(15)));
        assertThat(codeOf(token)).isEqualTo(ErrorCode.ACCESS_TOKEN_EXPIRED);
        clock.set(NOW.plus(Duration.ofDays(1)));
        assertThat(codeOf(token)).isEqualTo(ErrorCode.ACCESS_TOKEN_EXPIRED);
    }

    /** TC-08: sai chữ ký (khóa khác), sửa payload, alg=none, chuỗi rác → INVALID_ACCESS_TOKEN. */
    @Test
    void badSignatureTamperedNoneAndGarbageAreInvalid() {
        String otherKey = jwt("another-secret-0123456789-abcdefghijklmnopqrstu", validClaims());
        assertThat(codeOf(otherKey)).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);

        String good = issuer.issue(userId, List.of(), List.of()).value();
        String[] parts = good.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"" + UUID.randomUUID() + "\",\"iss\":\"shopsphere\",\"aud\":\"shopsphere-api\","
                        + "\"exp\":" + NOW.plusSeconds(600).getEpochSecond() + ",\"roles\":[],\"perms\":[]}")
                        .getBytes(StandardCharsets.UTF_8));
        assertThat(codeOf(parts[0] + "." + forgedPayload + "." + parts[2])).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);

        String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        assertThat(codeOf(header + "." + parts[1] + ".")).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);

        for (String garbage : new String[] {"abc.def.ghi", "not a jwt at all", "a.b", "....", "eyJ.eyJ.sig"}) {
            assertThat(codeOf(garbage)).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
        }
    }

    /** Token vừa hết hạn vừa sai chữ ký là INVALID (chữ ký kiểm trước, không lộ hạn dùng của token giả). */
    @Test
    void expiredWithBadSignatureIsInvalid() {
        String forged = jwt("another-secret-0123456789-abcdefghijklmnopqrstu",
                validClaims().expiresAt(NOW.minusSeconds(60)).issuedAt(NOW.minusSeconds(900)));
        assertThat(codeOf(forged)).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
    }

    /** TC-09: sai iss, sai aud, thiếu sub, thiếu exp, sub không phải UUID → INVALID_ACCESS_TOKEN. */
    @Test
    void wrongIssuerAudienceAndMissingOrMalformedClaimsAreInvalid() {
        assertThat(codeOf(jwt(SECRET, validClaims().issuer("evil")))).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
        assertThat(codeOf(jwt(SECRET, validClaims().audience(List.of("other-api"))))).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
        assertThat(codeOf(jwt(SECRET, JwtClaimsSet.builder().issuer("shopsphere").audience(List.of("shopsphere-api"))
                .expiresAt(NOW.plusSeconds(600)).claim("roles", List.of()).claim("perms", List.of()))))
                .isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
        assertThat(codeOf(jwt(SECRET, JwtClaimsSet.builder().subject(userId.toString()).issuer("shopsphere")
                .audience(List.of("shopsphere-api")).claim("roles", List.of()).claim("perms", List.of()))))
                .isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
        assertThat(codeOf(jwt(SECRET, validClaims().subject("not-a-uuid")))).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
    }

    /** TC-10: refresh token (chuỗi đục 43 ký tự base64url) → UNSUPPORTED_TOKEN_TYPE. */
    @Test
    void opaqueRefreshTokenIsUnsupportedType() {
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
        assertThat(refresh).hasSize(43);
        assertThat(codeOf(refresh)).isEqualTo(ErrorCode.UNSUPPORTED_TOKEN_TYPE);
    }

    /** TC-10: JWT ký đúng, đúng iss/aud nhưng không phải access token (thiếu roles/perms) → UNSUPPORTED_TOKEN_TYPE. */
    @Test
    void signedJwtThatIsNotAnAccessTokenIsUnsupportedType() {
        String notAccess = jwt(SECRET, JwtClaimsSet.builder().subject(userId.toString()).issuer("shopsphere")
                .audience(List.of("shopsphere-api")).issuedAt(NOW).expiresAt(NOW.plusSeconds(600)));
        assertThat(codeOf(notAccess)).isEqualTo(ErrorCode.UNSUPPORTED_TOKEN_TYPE);
    }

    /** Chuỗi 43 ký tự nhưng có ký tự ngoài base64url, hoặc độ dài khác, không bị coi là refresh token. */
    @ParameterizedTest
    @ValueSource(strings = {"short", "has space in it 0123456789012345678901234", "ké0123456789012345678901234567890123456789"})
    void nonRefreshShapedGarbageIsInvalid(String garbage) {
        assertThat(codeOf(garbage)).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
    }

    /** Thông điệp exception không chứa token. */
    @Test
    void exceptionNeverEchoesToken() {
        String token = "abc.def.ghi";
        assertThatThrownBy(() -> verifier.verify(token)).isInstanceOf(AccessTokenException.class)
                .satisfies(e -> assertThat(String.valueOf(e.getMessage())).doesNotContain(token));
    }

    /** Secret thiếu hoặc ngắn → không dựng được verifier (khớp JwtTokenService). */
    @Test
    void shortSecretIsRejected() {
        assertThatThrownBy(() -> new AccessTokenVerifier(props("short", "i", "a"), clock))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining("short");
    }

    /** Ticket 0038: {@code verifyClaims} trả userId và tập quyền từ claim {@code perms} (không trùng lặp, giữ nguyên chuỗi). */
    @Test
    void verifyClaimsReturnsUserIdAndPermissions() {
        String token = issuer.issue(userId, List.of("ADMIN"), List.of("user:read", "role:manage", "user:read")).value();

        AccessTokenClaims claims = verifier.verifyClaims(token);

        assertThat(claims.userId()).isEqualTo(userId);
        assertThat(claims.permissions()).containsExactlyInAnyOrder("user:read", "role:manage");
    }

    /** Token không có quyền nào cho ra tập quyền rỗng (không null). */
    @Test
    void verifyClaimsWithEmptyPermsIsEmptySet() {
        assertThat(verifier.verifyClaims(issuer.issue(userId, List.of("CUSTOMER"), List.of()).value()).permissions())
                .isEmpty();
    }

    /** {@code perms} sai kiểu (chuỗi, số) hoặc phần tử không phải chuỗi → INVALID_ACCESS_TOKEN, không ném lỗi khác. */
    @Test
    void malformedPermsClaimIsInvalid() {
        assertThat(codeOf(jwt(SECRET, validClaims().claim("perms", "user:read")))).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
        assertThat(codeOf(jwt(SECRET, validClaims().claim("perms", 5)))).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
        assertThat(codeOf(jwt(SECRET, validClaims().claim("perms", List.of("user:read", 7)))))
                .isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
    }
}
