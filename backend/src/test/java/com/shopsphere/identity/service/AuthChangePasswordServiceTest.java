package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.ChangePasswordRequest;
import com.shopsphere.identity.dto.ChangePasswordResponse;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.support.LogCapture;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.CannotCreateTransactionException;

/** Đơn vị cho {@link AuthChangePasswordService} (ticket 0034): kiểm khớp xác nhận, kết quả, 503 và log sạch. CP-06, CP-23, CP-27. */
class AuthChangePasswordServiceTest {

    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit/5", "t-20261225020000000");

    private final ChangePasswordWriter writer = mock(ChangePasswordWriter.class);
    private final AuthChangePasswordService service = new AuthChangePasswordService(writer);
    private final UUID userId = UUID.randomUUID();
    private final ChangePasswordRequest ok = new ChangePasswordRequest("OldPassword1", "NewPassword2", "NewPassword2");

    /** Trả nguyên kết quả của writer. */
    @Test
    void returnsWriterResult() {
        ChangePasswordResponse expected = new ChangePasswordResponse(ChangePasswordResponse.MESSAGE, Instant.now(), 3);
        when(writer.change(userId, ok, CLIENT)).thenReturn(expected);

        assertThat(service.changePassword(userId, ok, CLIENT)).isSameAs(expected);
    }

    /** CP-06: xác nhận khác mật khẩu mới (so chính xác, không trim) → PASSWORD_MISMATCH, không chạm DB. */
    @Test
    void mismatchIsRejectedBeforeAnyWrite() {
        for (String confirm : new String[] {"NewPassword3", "NewPassword2 ", "newpassword2", ""}) {
            ChangePasswordRequest bad = new ChangePasswordRequest("OldPassword1", "NewPassword2", confirm);
            assertThatThrownBy(() -> service.changePassword(userId, bad, CLIENT))
                    .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.PASSWORD_MISMATCH);
        }
        verify(writer, never()).change(any(), any(), any());
    }

    /** CP-23: lỗi hạ tầng tạm thời → 503, log không chứa chi tiết exception hay mật khẩu. */
    @Test
    void transientInfrastructureFailureBecomes503() {
        try (LogCapture logs = new LogCapture()) {
            for (RuntimeException failure : new RuntimeException[] {new CannotCreateTransactionException("jdbc:secret-url"),
                    new DataAccessResourceFailureException("password=hunter2"), new QueryTimeoutException("slow")}) {
                doThrow(failure).when(writer).change(any(), any(), any());
                assertThatThrownBy(() -> service.changePassword(userId, ok, CLIENT)).isInstanceOf(ApiException.class)
                        .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
            }
            assertThat(logs.allText()).doesNotContain("secret-url").doesNotContain("hunter2")
                    .doesNotContain("OldPassword1").doesNotContain("NewPassword2");
        }
    }

    /** Lỗi nghiệp vụ và lỗi khác được ném nguyên. */
    @Test
    void otherFailuresPropagateUnchanged() {
        ApiException business = new ApiException(ErrorCode.INVALID_CURRENT_PASSWORD);
        DataIntegrityViolationException other = new DataIntegrityViolationException("boom");
        when(writer.change(any(), any(), any())).thenThrow(business).thenThrow(other);

        assertThatThrownBy(() -> service.changePassword(userId, ok, CLIENT)).isSameAs(business);
        assertThatThrownBy(() -> service.changePassword(userId, ok, CLIENT)).isSameAs(other);
    }
}
