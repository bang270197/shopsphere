package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.LogoutResponse;
import com.shopsphere.support.LogCapture;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.CannotCreateTransactionException;

/** Đơn vị cho {@link AuthLogoutService} (ticket 0032): kết quả, ánh xạ lỗi hạ tầng sang 503, lỗi khác giữ nguyên (500). */
class AuthLogoutServiceTest {

    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit/5", "t-20261225020000000");

    private final LogoutWriter writer = mock(LogoutWriter.class);
    private final AuthLogoutService service = new AuthLogoutService(writer);
    private final UUID userId = UUID.randomUUID();

    /** Trả số phiên đã thu hồi cùng thông điệp tiếng Việt cố định. */
    @Test
    void returnsRevokedCountAndMessage() {
        when(writer.revokeAll(userId, CLIENT)).thenReturn(3);

        LogoutResponse response = service.logout(userId, CLIENT);

        assertThat(response.revokedSessions()).isEqualTo(3);
        assertThat(response.message()).isEqualTo(LogoutResponse.MESSAGE).isNotBlank();
    }

    /** Hạ tầng DB tạm thời không dùng được (mở transaction, mất kết nối, timeout) → 503, log chỉ có loại lỗi và userId. */
    @Test
    void transientInfrastructureFailureBecomes503() {
        try (LogCapture logs = new LogCapture()) {
            for (RuntimeException failure : new RuntimeException[] {new CannotCreateTransactionException("jdbc:secret-url"),
                    new DataAccessResourceFailureException("password=hunter2"), new QueryTimeoutException("slow")}) {
                doThrow(failure).when(writer).revokeAll(any(), any());
                assertThatThrownBy(() -> service.logout(userId, CLIENT)).isInstanceOf(ApiException.class)
                        .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
            }
            assertThat(logs.allText()).doesNotContain("secret-url").doesNotContain("hunter2");
        }
    }

    /** Lỗi khác (ví dụ vi phạm ràng buộc khi ghi sự kiện) không bị nuốt: ném nguyên cho handler toàn cục trả 500. */
    @Test
    void otherFailuresPropagateUnchanged() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("boom");
        when(writer.revokeAll(any(), any())).thenThrow(failure);

        assertThatThrownBy(() -> service.logout(userId, CLIENT)).isSameAs(failure);
    }
}
