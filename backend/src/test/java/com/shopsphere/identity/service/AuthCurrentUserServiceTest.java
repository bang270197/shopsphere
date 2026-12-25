package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.CurrentUserResponse;
import com.shopsphere.support.LogCapture;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.CannotCreateTransactionException;

/** Đơn vị cho {@link AuthCurrentUserService} (ticket 0033): chuyển kết quả, 503 cho lỗi hạ tầng tạm thời, lỗi khác giữ nguyên (500). ME-21. */
class AuthCurrentUserServiceTest {

    private final CurrentUserReader reader = mock(CurrentUserReader.class);
    private final AuthCurrentUserService service = new AuthCurrentUserService(reader);
    private final UUID userId = UUID.randomUUID();

    /** Trả nguyên kết quả của reader. */
    @Test
    void returnsReaderResult() {
        CurrentUserResponse expected = new CurrentUserResponse(userId, "customer01", "customer01@example.com",
                UserStatus.ACTIVE, List.of("CUSTOMER"), Instant.parse("2026-12-20T08:30:00Z"), null);
        when(reader.read(userId)).thenReturn(expected);

        assertThat(service.getCurrentUser(userId)).isSameAs(expected);
    }

    /** Lỗi nghiệp vụ 401/403 đi qua nguyên vẹn, không bị đổi thành 503. */
    @Test
    void businessErrorsPropagateUnchanged() {
        ApiException failure = new ApiException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        when(reader.read(userId)).thenThrow(failure);

        assertThatThrownBy(() -> service.getCurrentUser(userId)).isSameAs(failure);
    }

    /** Hạ tầng DB tạm thời không dùng được → 503; log chỉ có loại lỗi, không lộ thông điệp của exception. */
    @Test
    void transientInfrastructureFailureBecomes503() {
        try (LogCapture logs = new LogCapture()) {
            for (RuntimeException failure : new RuntimeException[] {new CannotCreateTransactionException("jdbc:secret-url"),
                    new DataAccessResourceFailureException("password=hunter2"), new QueryTimeoutException("slow")}) {
                doThrow(failure).when(reader).read(any());
                assertThatThrownBy(() -> service.getCurrentUser(userId)).isInstanceOf(ApiException.class)
                        .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
            }
            assertThat(logs.allText()).doesNotContain("secret-url").doesNotContain("hunter2");
        }
    }

    /** Lỗi khác không bị nuốt: ném nguyên cho handler toàn cục trả 500. */
    @Test
    void otherFailuresPropagateUnchanged() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("boom");
        when(reader.read(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.getCurrentUser(userId)).isSameAs(failure);
    }
}
