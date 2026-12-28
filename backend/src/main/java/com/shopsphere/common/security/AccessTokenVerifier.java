package com.shopsphere.common.security;

import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.config.JwtSecretGuard;
import com.shopsphere.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Kiểm access token Bearer tối thiểu (ticket 0032, ADR 0020 điểm 2): chữ ký HS256 bằng cùng {@code app.jwt.secret} với
 * {@code JwtTokenService}, {@code iss}, {@code aud}, {@code exp} theo {@link Clock} được tiêm (không nới sai lệch đồng
 * hồ), {@code sub} là UUID và đúng loại access token. <b>Không</b> tra DB (không biết trạng thái user).
 * <p>
 * Quy tắc phân loại lỗi (thứ tự cố định):
 * <ol>
 *   <li>Chuỗi đúng dạng refresh token (43 ký tự base64url, không có dấu chấm) → {@code UNSUPPORTED_TOKEN_TYPE}.</li>
 *   <li>Không phải JWT hợp lệ (rác, {@code alg=none}, sai chữ ký, bị sửa) → {@code INVALID_ACCESS_TOKEN}; chữ ký được
 *       kiểm trước nên token giả không bao giờ lộ là "hết hạn".</li>
 *   <li>Chữ ký đúng: chỉ lỗi duy nhất là hết hạn → {@code ACCESS_TOKEN_EXPIRED}; sai {@code iss}/{@code aud}, thiếu
 *       {@code exp}/{@code sub} hoặc {@code sub} không phải UUID → {@code INVALID_ACCESS_TOKEN}.</li>
 *   <li>Hợp lệ nhưng thiếu {@code roles}/{@code perms} (không phải access token do hệ thống phát) →
 *       {@code UNSUPPORTED_TOKEN_TYPE}.</li>
 * </ol>
 */
public class AccessTokenVerifier {

    /** Mã lỗi nội bộ của validator để phân biệt hết hạn với các lỗi khác. */
    private static final String EXPIRED = "token_expired";

    /** Refresh token do hệ thống phát: 32 byte ngẫu nhiên, base64url không đệm = 43 ký tự. */
    private static final Pattern REFRESH_TOKEN_SHAPE = Pattern.compile("[A-Za-z0-9_-]{43}");

    private final NimbusJwtDecoder decoder;

    /**
     * Dựng bộ kiểm từ cấu hình. Ném {@link IllegalStateException} nếu secret thiếu hoặc ngắn hơn
     * {@value JwtSecretGuard#MIN_SECRET_BYTES} byte; thông báo không in secret.
     */
    public AccessTokenVerifier(AppProperties props, Clock clock) {
        String secret = props.jwt().secret();
        byte[] key = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < JwtSecretGuard.MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT secret thiếu hoặc ngắn hơn " + JwtSecretGuard.MIN_SECRET_BYTES + " byte");
        }
        this.decoder = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(key, "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build();
        String issuer = props.jwt().issuer();
        String audience = props.jwt().audience();
        // Thay validator mặc định (có sai lệch đồng hồ 60 giây) bằng validator chặt dùng Clock được tiêm.
        decoder.setJwtValidator(jwt -> validate(jwt, issuer, audience, clock));
    }

    /**
     * Kiểm token và trả {@code userId} (claim {@code sub}).
     *
     * @param token chuỗi token sau {@code Bearer }, không rỗng
     * @throws AccessTokenException mang mã 401 phù hợp; không bao giờ chứa chuỗi token
     */
    public UUID verify(String token) {
        return verifyClaims(token).userId();
    }

    /**
     * Kiểm token như {@link #verify(String)} và trả thêm các quyền trong claim {@code perms} (ticket 0038, ADR 0024
     * điểm 1). Claim {@code perms} không phải danh sách chuỗi → {@code INVALID_ACCESS_TOKEN}.
     *
     * @param token chuỗi token sau {@code Bearer }, không rỗng
     * @throws AccessTokenException mang mã 401 phù hợp; không bao giờ chứa chuỗi token
     */
    public AccessTokenClaims verifyClaims(String token) {
        if (REFRESH_TOKEN_SHAPE.matcher(token).matches()) {
            throw new AccessTokenException(ErrorCode.UNSUPPORTED_TOKEN_TYPE);
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(token);
        } catch (JwtValidationException e) {
            boolean onlyExpired = e.getErrors().stream().allMatch(err -> EXPIRED.equals(err.getErrorCode()));
            throw new AccessTokenException(onlyExpired ? ErrorCode.ACCESS_TOKEN_EXPIRED : ErrorCode.INVALID_ACCESS_TOKEN);
        } catch (JwtException | IllegalArgumentException e) {
            throw new AccessTokenException(ErrorCode.INVALID_ACCESS_TOKEN);
        }
        if (jwt.getClaim("roles") == null || jwt.getClaim("perms") == null) {
            throw new AccessTokenException(ErrorCode.UNSUPPORTED_TOKEN_TYPE);
        }
        return new AccessTokenClaims(UUID.fromString(jwt.getSubject()), permissionsOf(jwt)); // sub đã được validator xác nhận là UUID
    }

    /** Đọc claim {@code perms}: phải là danh sách toàn chuỗi, ngược lại token bị coi là không hợp lệ. */
    private static Set<String> permissionsOf(Jwt jwt) {
        Object claim = jwt.getClaim("perms");
        if (!(claim instanceof Collection<?> values)) {
            throw new AccessTokenException(ErrorCode.INVALID_ACCESS_TOKEN);
        }
        Set<String> permissions = new HashSet<>();
        for (Object value : values) {
            if (!(value instanceof String code)) {
                throw new AccessTokenException(ErrorCode.INVALID_ACCESS_TOKEN);
            }
            permissions.add(code);
        }
        return permissions;
    }

    /** Kiểm {@code exp}, {@code nbf}, {@code iss}, {@code aud}, {@code sub}; gom đủ lỗi để biết "chỉ hết hạn" hay không. */
    private static OAuth2TokenValidatorResult validate(Jwt jwt, String issuer, String audience, Clock clock) {
        Instant now = Instant.now(clock);
        List<OAuth2Error> errors = new java.util.ArrayList<>();
        Instant exp = jwt.getExpiresAt();
        if (exp == null) {
            errors.add(new OAuth2Error("invalid_token", "exp missing", null));
        } else if (!exp.isAfter(now)) {
            errors.add(new OAuth2Error(EXPIRED, "expired", null));
        }
        if (jwt.getNotBefore() != null && jwt.getNotBefore().isAfter(now)) {
            errors.add(new OAuth2Error("invalid_token", "not yet valid", null));
        }
        if (!issuer.equals(jwt.getClaimAsString("iss"))) {
            errors.add(new OAuth2Error("invalid_token", "iss", null));
        }
        if (jwt.getAudience() == null || !jwt.getAudience().contains(audience)) {
            errors.add(new OAuth2Error("invalid_token", "aud", null));
        }
        if (!isUuid(jwt.getSubject())) {
            errors.add(new OAuth2Error("invalid_token", "sub", null));
        }
        return errors.isEmpty() ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(errors);
    }

    /** {@code sub} là UUID dạng chuẩn (36 ký tự, có gạch nối). */
    private static boolean isUuid(String value) {
        if (value == null || value.length() != 36) {
            return false;
        }
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
