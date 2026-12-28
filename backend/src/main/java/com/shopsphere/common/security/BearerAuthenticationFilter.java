package com.shopsphere.common.security;

import com.shopsphere.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bộ xác thực Bearer tối thiểu (ticket 0032, ADR 0020 điểm 2): <b>chỉ</b> áp cho request khớp {@code matcher} (hiện là
 * {@code POST /api/v1/auth/logout}, {@code GET /api/v1/auth/me} (ticket 0033) và {@code POST /api/v1/auth/change-password}
 * (ticket 0034)); mọi request khác đi qua nguyên vẹn nên login/register vẫn công khai kể cả khi mang
 * header {@code Authorization} rác. Token hợp lệ → đặt {@code Authentication} mang {@code userId} (UUID, claim {@code sub})
 * vào {@code SecurityContext} cùng các quyền trong claim {@code perms} làm authority (ticket 0038: kiểm {@code user:read} bằng chữ ký token, không tra DB; ADR 0024 điểm 1). Token thiếu hoặc sai → gọi thẳng
 * {@link AuthenticationEntryPoint} với {@link AccessTokenException} để trả 401 dạng bao đúng mã. Không tra DB. Không phải
 * Spring bean (tránh bị đăng ký thêm ở servlet container ngoài chuỗi bảo mật); {@code SecurityConfig} tự dựng.
 * Chuỗi token không bao giờ được ghi log.
 */
@Log4j2
public class BearerAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final AccessTokenVerifier verifier;
    private final RequestMatcher matcher;
    private final AuthenticationEntryPoint entryPoint;

    /** Dựng bộ lọc cho các request khớp {@code matcher}. */
    public BearerAuthenticationFilter(AccessTokenVerifier verifier, RequestMatcher matcher,
            AuthenticationEntryPoint entryPoint) {
        this.verifier = verifier;
        this.matcher = matcher;
        this.entryPoint = entryPoint;
    }

    /** Bỏ qua mọi request không khớp matcher. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !matcher.matches(request);
    }

    /** Xác thực Bearer; lỗi thì trả 401 ngay, không chạy tiếp chuỗi lọc. */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        AccessTokenClaims claims;
        try {
            claims = verifier.verifyClaims(bearerToken(request));
        } catch (AccessTokenException e) {
            SecurityContextHolder.clearContext();
            // Chỉ ghi mã lỗi: không bao giờ ghi header Authorization hay token (conventions mục 8).
            log.warn("Từ chối access token: lý do={}", e.getErrorCode());
            entryPoint.commence(request, response, e);
            return;
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(claims.userId(), null,
                claims.permissions().stream().map(SimpleGrantedAuthority::new).toList()));
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }

    /**
     * Lấy token từ {@code Authorization: Bearer <token>} (lược đồ không phân biệt hoa thường theo RFC 7235).
     *
     * @throws AccessTokenException {@code MISSING_ACCESS_TOKEN} khi không có header, sai lược đồ hoặc token rỗng
     */
    private static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || header.length() < BEARER_PREFIX.length()
                || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            throw new AccessTokenException(ErrorCode.MISSING_ACCESS_TOKEN);
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new AccessTokenException(ErrorCode.MISSING_ACCESS_TOKEN);
        }
        return token;
    }
}
