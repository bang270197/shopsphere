package com.shopsphere.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.support.LogCapture;
import jakarta.servlet.FilterChain;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/** Đơn vị cho {@link BearerAuthenticationFilter} (ticket 0032): phạm vi áp dụng, đặt principal, lỗi 401 và log sạch. */
class BearerAuthenticationFilterTest {

    private final AccessTokenVerifier verifier = mock(AccessTokenVerifier.class);
    private final AuthenticationEntryPoint entryPoint = mock(AuthenticationEntryPoint.class);
    private final BearerAuthenticationFilter filter = new BearerAuthenticationFilter(verifier,
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/logout"), entryPoint);

    /** Không để SecurityContext của test này rò sang test khác. */
    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static MockHttpServletRequest post(String path, String authorization) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRequestURI(path);
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        return request;
    }

    /** Request không khớp matcher (đường dẫn khác, phương thức khác) đi qua nguyên vẹn, không gọi verifier. */
    @Test
    void nonMatchingRequestsPassThroughUntouched() throws Exception {
        FilterChain chain = mock(FilterChain.class);
        for (MockHttpServletRequest request : new MockHttpServletRequest[] {post("/api/v1/auth/login", "Bearer garbage"),
                post("/api/v1/auth/register", null), new MockHttpServletRequest("GET", "/api/v1/auth/logout")}) {
            request.setRequestURI(request.getRequestURI());
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }
        verify(verifier, never()).verifyClaims(anyString());
        verify(entryPoint, never()).commence(any(), any(), any());
    }

    /** Token hợp lệ (lược đồ "bearer" viết thường vẫn nhận): principal là userId trong lúc chạy chuỗi lọc, không có quyền. */
    @Test
    void validTokenSetsUserIdPrincipalDuringChain() throws Exception {
        UUID userId = UUID.randomUUID();
        when(verifier.verifyClaims("tok.en.value")).thenReturn(new AccessTokenClaims(userId, java.util.Set.of()));
        AtomicReference<Authentication> seen = new AtomicReference<>();
        FilterChain chain = (req, res) -> seen.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(post("/api/v1/auth/logout", "bearer  tok.en.value "), new MockHttpServletResponse(), chain);

        assertThat(seen.get().getPrincipal()).isEqualTo(userId);
        assertThat(seen.get().getAuthorities()).isEmpty();
        assertThat(seen.get().isAuthenticated()).isTrue();
    }

    /** Thiếu header, sai lược đồ hoặc Bearer rỗng → entry point nhận MISSING_ACCESS_TOKEN, chuỗi lọc không chạy. */
    @Test
    void missingHeaderGoesToEntryPointWithoutVerifying() throws Exception {
        FilterChain chain = mock(FilterChain.class);
        for (String header : new String[] {null, "Basic abc", "Bearer", "Bearer   ", "Bear er x"}) {
            filter.doFilter(post("/api/v1/auth/logout", header), new MockHttpServletResponse(), chain);
        }

        ArgumentCaptor<org.springframework.security.core.AuthenticationException> captor =
                ArgumentCaptor.forClass(org.springframework.security.core.AuthenticationException.class);
        verify(entryPoint, org.mockito.Mockito.times(5)).commence(any(), any(), captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(e -> assertThat(((AccessTokenException) e).getErrorCode())
                .isEqualTo(ErrorCode.MISSING_ACCESS_TOKEN));
        verify(verifier, never()).verifyClaims(anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    /** Verifier từ chối → entry point nhận đúng mã, chuỗi lọc không chạy, context sạch và log không chứa token. */
    @Test
    void rejectedTokenGoesToEntryPointAndIsNeverLogged() throws Exception {
        String secretToken = "super.secret.token";
        when(verifier.verifyClaims(secretToken)).thenThrow(new AccessTokenException(ErrorCode.ACCESS_TOKEN_EXPIRED));
        FilterChain chain = mock(FilterChain.class);

        try (LogCapture logs = new LogCapture()) {
            filter.doFilter(post("/api/v1/auth/logout", "Bearer " + secretToken), new MockHttpServletResponse(), chain);
            assertThat(logs.allText()).contains("ACCESS_TOKEN_EXPIRED").doesNotContain(secretToken)
                    .doesNotContain("Authorization");
        }

        ArgumentCaptor<org.springframework.security.core.AuthenticationException> captor =
                ArgumentCaptor.forClass(org.springframework.security.core.AuthenticationException.class);
        verify(entryPoint).commence(any(), any(), captor.capture());
        assertThat(((AccessTokenException) captor.getValue()).getErrorCode()).isEqualTo(ErrorCode.ACCESS_TOKEN_EXPIRED);
        assertThat(captor.getValue().getMessage()).doesNotContain(secretToken);
        verify(chain, never()).doFilter(any(), any());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    /** Ticket 0038: các quyền trong claim {@code perms} trở thành authority của Authentication (để kiểm {@code user:read}). */
    @Test
    void permissionsBecomeAuthorities() throws Exception {
        UUID userId = UUID.randomUUID();
        when(verifier.verifyClaims("tok.en.value"))
                .thenReturn(new AccessTokenClaims(userId, java.util.Set.of("user:read", "role:manage")));
        AtomicReference<Authentication> seen = new AtomicReference<>();
        FilterChain chain = (req, res) -> seen.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(post("/api/v1/auth/logout", "Bearer tok.en.value"), new MockHttpServletResponse(), chain);

        assertThat(seen.get().getAuthorities()).extracting(Object::toString)
                .containsExactlyInAnyOrder("user:read", "role:manage");
    }
}
