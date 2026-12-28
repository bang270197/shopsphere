package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.LoginRequest;
import com.shopsphere.identity.dto.LoginResult;
import com.shopsphere.identity.mapper.LoginMapperImpl;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.support.LogCapture;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Unit test {@link AuthLoginService} (ticket 0031, việc 3): thứ tự xử lý (tìm user → BCrypt → khóa dòng → quyết định),
 * BCrypt giả khi không tìm thấy, ánh xạ kết quả sang response/lỗi, 503 khi DB tạm thời hỏng, log sạch. Ánh xạ TC-10,
 * TC-13, TC-14, TC-18, TC-21, TC-31, TC-38, TC-48.
 */
class AuthLoginServiceTest {

    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit/5", "t-20261224100000000");
    private static final String IDENTIFIER = "customer01@example.com";
    private static final String PASSWORD = "StrongPass123";
    private static final String CAPTCHA_ID = "11111111-2222-3333-4444-555555555555";
    private static final String CAPTCHA_ANSWER = "A7K9PX";

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final LoginWriter writer = mock(LoginWriter.class);
    private final JwtTokenService jwt = mock(JwtTokenService.class);
    private final CaptchaService captcha = mock(CaptchaService.class);
    private final AuthLoginService service = new AuthLoginService(users, encoder, writer, jwt, new LoginMapperImpl(),
            captcha);

    private final UUID userId = UUID.randomUUID();
    private User user;
    private LogCapture logs;

    /** Người dùng giả có bản băm giả; bộ mã hóa giả sinh "dummy-hash" cho BCrypt giả. */
    @BeforeEach
    void setUp() {
        logs = new LogCapture();
        user = new User("customer01", IDENTIFIER, "stored-hash-value", "Nguyễn Văn A", "0912345678");
        ReflectionTestUtils.setField(user, "id", userId);
        when(encoder.encode(anyString())).thenReturn("dummy-hash");
        service.init();
    }

    /** Gỡ bộ bắt log. */
    @AfterEach
    void tearDown() {
        logs.close();
    }

    /** Kết quả thành công của writer cho người dùng giả. */
    private LoginOutcome success() {
        return LoginOutcome.success(user, List.of("CUSTOMER"), List.of("order:create", "product:read"),
                new RefreshTokenService.IssuedRefreshToken("raw-refresh", Instant.now(), Duration.ofDays(7)));
    }

    /** TC-10, TC-31: thành công → response đúng cấu trúc, access token từ JwtTokenService, refresh token tách riêng. */
    @Test
    void successBuildsResponseAndKeepsRefreshTokenOutOfBody() {
        when(users.findByIdentifier(IDENTIFIER)).thenReturn(Optional.of(user));
        when(encoder.matches(PASSWORD, "stored-hash-value")).thenReturn(true);
        when(writer.apply(userId, true, CLIENT)).thenReturn(success());
        when(jwt.issue(userId, List.of("CUSTOMER"), List.of("order:create", "product:read")))
                .thenReturn(new JwtTokenService.AccessToken("jwt-value", 900));

        LoginResult result = service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT);

        assertThat(result.body().accessToken()).isEqualTo("jwt-value");
        assertThat(result.body().tokenType()).isEqualTo("Bearer");
        assertThat(result.body().expiresIn()).isEqualTo(900);
        assertThat(result.body().user().id()).isEqualTo(userId);
        assertThat(result.body().user().username()).isEqualTo("customer01");
        assertThat(result.body().user().email()).isEqualTo(IDENTIFIER);
        assertThat(result.body().user().status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(result.body().user().roles()).containsExactly("CUSTOMER");
        assertThat(result.refreshToken()).isEqualTo("raw-refresh");
        assertThat(result.refreshTokenLifetime()).isEqualTo(Duration.ofDays(7));
        assertThat(result.body().toString()).doesNotContain("raw-refresh");
        assertThat(result.toString()).doesNotContain("raw-refresh").doesNotContain("jwt-value");
    }

    /** Thứ tự: tìm user, rồi BCrypt, rồi mới vào transaction khóa dòng (BCrypt nằm ngoài transaction). */
    @Test
    void bcryptRunsBeforeTheWriterTransaction() {
        when(users.findByIdentifier(IDENTIFIER)).thenReturn(Optional.of(user));
        when(encoder.matches(PASSWORD, "stored-hash-value")).thenReturn(false);
        when(writer.apply(userId, false, CLIENT)).thenReturn(LoginOutcome.invalidCredentials());

        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT))
                .isInstanceOf(ApiException.class);

        InOrder order = inOrder(users, encoder, writer);
        order.verify(users).findByIdentifier(IDENTIFIER);
        order.verify(encoder).matches(PASSWORD, "stored-hash-value");
        order.verify(writer).apply(userId, false, CLIENT);
    }

    /** TC-13: sai mật khẩu → INVALID_CREDENTIALS, không phát token. */
    @Test
    void wrongPasswordIsInvalidCredentials() {
        when(users.findByIdentifier(IDENTIFIER)).thenReturn(Optional.of(user));
        when(encoder.matches(anyString(), anyString())).thenReturn(false);
        when(writer.apply(userId, false, CLIENT)).thenReturn(LoginOutcome.invalidCredentials());

        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
        verifyNoInteractions(jwt);
    }

    /** TC-14, TC-18: không tìm thấy → vẫn chạy BCrypt với bản băm giả, không vào writer, cùng lỗi INVALID_CREDENTIALS. */
    @Test
    void unknownIdentifierRunsDummyBcryptAndSameError() {
        when(users.findByIdentifier(IDENTIFIER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));

        verify(encoder).matches(PASSWORD, "dummy-hash");
        verify(writer, never()).apply(any(), anyBoolean(), any());
        verifyNoInteractions(jwt);
    }

    /** TC-21: đang khóa + đúng mật khẩu → ACCOUNT_TEMPORARILY_LOCKED (423), không phát token. */
    @Test
    void lockedAccountIsReportedAs423() {
        when(users.findByIdentifier(IDENTIFIER)).thenReturn(Optional.of(user));
        when(encoder.matches(PASSWORD, "stored-hash-value")).thenReturn(true);
        when(writer.apply(userId, true, CLIENT)).thenReturn(LoginOutcome.accountLocked());

        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_TEMPORARILY_LOCKED));
        verifyNoInteractions(jwt);
    }

    /** TC-48: DB tạm thời không dùng được (tra cứu hoặc transaction) → 503 SERVICE_UNAVAILABLE, không lộ chi tiết. */
    @Test
    void temporaryDatabaseFailureBecomes503() {
        when(users.findByIdentifier(IDENTIFIER)).thenThrow(new DataAccessResourceFailureException("db secret host"));
        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));

        doReturn(Optional.of(user)).when(users).findByIdentifier(IDENTIFIER);
        when(encoder.matches(anyString(), anyString())).thenReturn(true);
        doThrow(new CannotCreateTransactionException("no connection")).when(writer).apply(any(), anyBoolean(), any());
        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));

        doThrow(new QueryTimeoutException("timeout")).when(writer).apply(any(), anyBoolean(), any());
        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
        assertThat(logs.allText()).doesNotContain("db secret host").doesNotContain("no connection");
    }

    /** Lỗi bất ngờ (không phải DB tạm thời) không bị nuốt thành 503: ném tiếp để thành 500. */
    @Test
    void unexpectedErrorsPropagate() {
        when(users.findByIdentifier(IDENTIFIER)).thenThrow(new IllegalStateException("bug"));
        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT))
                .isInstanceOf(IllegalStateException.class);
    }

    /** TC-38: log không chứa mật khẩu, bản băm, identifier hay token ở mọi nhánh. */
    @Test
    void logsNeverContainSecretsOrIdentifier() {
        when(users.findByIdentifier(IDENTIFIER)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT));
        when(users.findByIdentifier(IDENTIFIER)).thenReturn(Optional.of(user));
        when(encoder.matches(anyString(), anyString())).thenReturn(false);
        when(writer.apply(any(), anyBoolean(), any())).thenReturn(LoginOutcome.invalidCredentials());
        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT));

        assertThat(logs.allText()).doesNotContain(PASSWORD).doesNotContain("stored-hash-value")
                .doesNotContain("dummy-hash").doesNotContain(IDENTIFIER).doesNotContain("customer01");
        assertThat(logs.entries()).isNotEmpty();
    }

    /** Khởi tạo tính bản băm giả đúng một lần (không tính lại mỗi request). */
    @Test
    void dummyHashIsComputedOnce() {
        when(users.findByIdentifier(eq(IDENTIFIER))).thenReturn(Optional.empty());
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER), CLIENT));
        }
        verify(encoder, org.mockito.Mockito.times(1)).encode(anyString());
    }

    /** CAP-12/13/14 (service): CAPTCHA lỗi thì dừng NGAY, không tra user, không BCrypt, không writer (không đụng đếm sai). */
    @Test
    void captchaFailureStopsBeforeAnyUserLookup() {
        for (ErrorCode code : new ErrorCode[] {ErrorCode.CAPTCHA_REQUIRED, ErrorCode.CAPTCHA_INVALID,
                ErrorCode.SERVICE_UNAVAILABLE}) {
            doThrow(new ApiException(code)).when(captcha).verifyAndConsume(CAPTCHA_ID, CAPTCHA_ANSWER);

            assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER),
                    CLIENT)).isInstanceOf(ApiException.class).extracting(e -> ((ApiException) e).getErrorCode())
                    .isEqualTo(code);
        }
        verifyNoInteractions(users, writer, jwt);
        verify(encoder, never()).matches(anyString(), anyString());
    }

    /** CAP-16 (service): CAPTCHA được kiểm trước khi tra user (thứ tự ADR 0023 điểm 8). */
    @Test
    void captchaIsVerifiedBeforeTheUserLookup() {
        when(users.findByIdentifier(IDENTIFIER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest(IDENTIFIER, PASSWORD, CAPTCHA_ID, CAPTCHA_ANSWER),
                CLIENT)).isInstanceOf(ApiException.class);

        InOrder order = inOrder(captcha, users);
        order.verify(captcha).verifyAndConsume(CAPTCHA_ID, CAPTCHA_ANSWER);
        order.verify(users).findByIdentifier(IDENTIFIER);
    }
}
