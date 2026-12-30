package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.UserDeleteResponse;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.support.LogCapture;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.CannotCreateTransactionException;

/** Đơn vị cho {@link UserDeleteService} (ticket 0042): kết quả đi nguyên, lỗi nghiệp vụ đi nguyên, 503 cho lỗi hạ tầng, quyền khai báo đúng, log sạch. XD-34, XD-35. */
class UserDeleteServiceTest {

    private final UserDeleteWriter writer = mock(UserDeleteWriter.class);
    private final UserRepository users = mock(UserRepository.class);
    private final UserDeleteService service = new UserDeleteService(writer, users);
    private final UUID actor = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final ClientContext client = new ClientContext("127.0.0.1", "JUnit", "admin-20261229023000000");

    /** Trả nguyên kết quả của writer. */
    @Test
    void returnsWriterResult() {
        UserDeleteResponse expected = UserDeleteResponse.of(id, Instant.EPOCH, 2);
        when(writer.delete(actor, id, client)).thenReturn(expected);

        assertThat(service.delete(actor, id, client)).isSameAs(expected);
    }

    /** Mọi ApiException nghiệp vụ (404, 403, 409) đi qua nguyên vẹn, không bị đổi thành 503. */
    @Test
    void businessErrorsPropagate() {
        for (ErrorCode code : new ErrorCode[] {ErrorCode.USER_NOT_FOUND, ErrorCode.SELF_DELETE_NOT_ALLOWED,
                ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED}) {
            doThrow(new ApiException(code)).when(writer).delete(any(), any(), any());

            assertThatThrownBy(() -> service.delete(actor, id, client)).isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(code);
        }
    }

    /** XD-34: lỗi hạ tầng tạm thời của DB → 503 SERVICE_UNAVAILABLE, không lộ thông điệp gốc ở log; lỗi khác thành 500 (ném nguyên). */
    @Test
    void infrastructureFailuresBecome503() {
        for (RuntimeException e : new RuntimeException[] {new DataAccessResourceFailureException("jdbc:postgresql://secret-host"),
                new CannotCreateTransactionException("secret-host"), new QueryTimeoutException("secret-host")}) {
            doThrow(e).when(writer).delete(any(), any(), any());
            try (LogCapture logs = new LogCapture()) {
                assertThatThrownBy(() -> service.delete(actor, id, client)).isInstanceOf(ApiException.class)
                        .extracting(x -> ((ApiException) x).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
                assertThat(logs.allText()).doesNotContain("secret-host");
            }
        }
        IllegalStateException boom = new IllegalStateException("boom");
        doThrow(boom).when(writer).delete(any(), any(), any());
        assertThatThrownBy(() -> service.delete(actor, id, client)).isSameAs(boom);
    }

    /** XD-04, XD-20: requireDeletable → 404 khi không có user chưa xóa; XD-21: 404 đến trước tự xóa. */
    @Test
    void requireDeletableChecksExistenceThenSelf() {
        when(users.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.requireDeletable(id, id)).extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_FOUND);

        when(users.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(mock(User.class)));
        assertThatThrownBy(() -> service.requireDeletable(id, id)).extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.SELF_DELETE_NOT_ALLOWED);
        service.requireDeletable(actor, id); // không ném
    }

    /** requireDeletable đổi lỗi hạ tầng sang 503 như bước ghi. */
    @Test
    void requireDeletableMaps503() {
        when(users.findByIdAndDeletedAtIsNull(id)).thenThrow(new DataAccessResourceFailureException("x"));

        assertThatThrownBy(() -> service.requireDeletable(actor, id)).extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
    }

    /** Quyền user:delete khai báo ở cả hai method (lớp phòng thủ thứ hai sau SecurityConfig). */
    @Test
    void declaresUserDeleteAuthority() throws Exception {
        for (var m : new java.lang.reflect.Method[] {
                UserDeleteService.class.getMethod("delete", UUID.class, UUID.class, ClientContext.class),
                UserDeleteService.class.getMethod("requireDeletable", UUID.class, UUID.class)}) {
            assertThat(m.getAnnotation(PreAuthorize.class).value()).isEqualTo("hasAuthority('user:delete')");
        }
    }
}
