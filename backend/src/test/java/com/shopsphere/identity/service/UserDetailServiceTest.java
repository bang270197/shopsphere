package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.PermissionCode;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.UserDetailResponse;
import com.shopsphere.support.LogCapture;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.CannotCreateTransactionException;

/** Đơn vị cho {@link UserDetailService} (ticket 0039): chuyển kết quả, 404 đi nguyên, 503 cho lỗi hạ tầng tạm thời, quyền khai báo đúng, log sạch. UD-26, UD-27. */
class UserDetailServiceTest {

    private final UserDetailReader reader = mock(UserDetailReader.class);
    private final UserDetailService service = new UserDetailService(reader);
    private final UUID id = UUID.randomUUID();

    /** Trả nguyên kết quả của reader. */
    @Test
    void returnsReaderResult() {
        UserDetailResponse expected = new UserDetailResponse(id, "u", "u@example.com", UserStatus.ACTIVE, List.of(),
                Instant.EPOCH, Instant.EPOCH, null, null);
        when(reader.read(id)).thenReturn(expected);

        assertThat(service.getById(id)).isSameAs(expected);
    }

    /** 404 USER_NOT_FOUND của reader đi qua nguyên vẹn (không bị đổi thành 503). */
    @Test
    void notFoundPropagates() {
        when(reader.read(id)).thenThrow(new ApiException(ErrorCode.USER_NOT_FOUND));

        assertThatThrownBy(() -> service.getById(id)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);
    }

    /** Hạ tầng DB tạm thời không dùng được → 503; log chỉ có loại lỗi, không lộ thông điệp exception. */
    @Test
    void transientInfrastructureFailureBecomes503() {
        try (LogCapture logs = new LogCapture()) {
            for (RuntimeException failure : new RuntimeException[] {new CannotCreateTransactionException("jdbc:secret-url"),
                    new DataAccessResourceFailureException("password=hunter2"), new QueryTimeoutException("slow")}) {
                doThrow(failure).when(reader).read(any());
                assertThatThrownBy(() -> service.getById(id)).isInstanceOf(ApiException.class)
                        .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
            }
            assertThat(logs.allText()).doesNotContain("secret-url").doesNotContain("hunter2");
        }
    }

    /** Lỗi không phải hạ tầng tạm thời đi qua nguyên vẹn (thành 500 ở GlobalExceptionHandler). */
    @Test
    void otherFailuresPropagateUnchanged() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("boom");
        doThrow(failure).when(reader).read(any());

        assertThatThrownBy(() -> service.getById(id)).isSameAs(failure);
    }

    /** Quyền khai báo ở method khớp mã quyền user:read của PermissionCode (không lệch chuỗi). */
    @Test
    void preAuthorizeMatchesPermissionCode() throws Exception {
        PreAuthorize pre = UserDetailService.class.getMethod("getById", UUID.class).getAnnotation(PreAuthorize.class);

        assertThat(pre).isNotNull();
        assertThat(pre.value()).isEqualTo("hasAuthority('" + PermissionCode.USER_READ.getCode() + "')");
    }
}
