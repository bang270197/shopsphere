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
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.UpdateUserRequest;
import com.shopsphere.identity.dto.UserUpdateResponse;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.support.LogCapture;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.CannotCreateTransactionException;

/** Đơn vị cho {@link UserUpdateService} (ticket 0040): chuyển kết quả, lỗi nghiệp vụ đi nguyên, 503 cho lỗi hạ tầng, quyền khai báo đúng, log sạch. UU-49, UU-44. */
class UserUpdateServiceTest {

    private final UserUpdateWriter writer = mock(UserUpdateWriter.class);
    private final UserRepository users = mock(UserRepository.class);
    private final UserUpdateService service = new UserUpdateService(writer, users);
    private final UUID actor = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final UpdateUserRequest request = new UpdateUserRequest(null, "secret@example.com", null);
    private final ClientContext client = new ClientContext("127.0.0.1", "JUnit", "admin-20261228093000000");

    /** Trả nguyên kết quả của writer. */
    @Test
    void returnsWriterResult() {
        UserUpdateResponse expected = new UserUpdateResponse(id, "u", "u@example.com", UserStatus.ACTIVE, Instant.EPOCH, 3);
        when(writer.update(actor, id, request, client)).thenReturn(expected);

        assertThat(service.update(actor, id, request, client)).isSameAs(expected);
    }

    /** Mọi ApiException nghiệp vụ (404, 403, 409) đi qua nguyên vẹn, không bị đổi thành 503. */
    @Test
    void businessErrorsPropagate() {
        for (ErrorCode code : new ErrorCode[] {ErrorCode.USER_NOT_FOUND, ErrorCode.SELF_UPDATE_NOT_ALLOWED,
                ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED, ErrorCode.USERNAME_ALREADY_EXISTS}) {
            doThrow(new ApiException(code)).when(writer).update(any(), any(), any(), any());

            assertThatThrownBy(() -> service.update(actor, id, request, client)).isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(code);
        }
    }

    /** UU-49: hạ tầng DB tạm thời không dùng được → 503; log chỉ có loại lỗi và không có email/URL/mật khẩu. */
    @Test
    void transientInfrastructureFailureBecomes503() {
        try (LogCapture logs = new LogCapture()) {
            for (RuntimeException failure : new RuntimeException[] {new CannotCreateTransactionException("jdbc:secret-url"),
                    new DataAccessResourceFailureException("password=hunter2"), new QueryTimeoutException("slow")}) {
                doThrow(failure).when(writer).update(any(), any(), any(), any());
                assertThatThrownBy(() -> service.update(actor, id, request, client)).isInstanceOf(ApiException.class)
                        .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
            }
            assertThat(logs.allText()).doesNotContain("secret-url").doesNotContain("hunter2")
                    .doesNotContain("secret@example.com");
        }
    }

    /** Lỗi không phải hạ tầng tạm thời đi qua nguyên vẹn (thành 500 ở GlobalExceptionHandler). */
    @Test
    void otherFailuresPropagateUnchanged() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("boom");
        doThrow(failure).when(writer).update(any(), any(), any(), any());

        assertThatThrownBy(() -> service.update(actor, id, request, client)).isSameAs(failure);
    }

    /** Quyền khai báo ở method khớp mã quyền user:update của PermissionCode (không lệch chuỗi). */
    @Test
    void preAuthorizeMatchesPermissionCode() throws Exception {
        PreAuthorize pre = UserUpdateService.class
                .getMethod("update", UUID.class, UUID.class, UpdateUserRequest.class, ClientContext.class)
                .getAnnotation(PreAuthorize.class);

        assertThat(pre).isNotNull();
        assertThat(pre.value()).isEqualTo("hasAuthority('" + PermissionCode.USER_UPDATE.getCode() + "')");
    }

    /** Service điều phối không được là transaction (để bắt cả lỗi mở/commit transaction và đổi sang 503). */
    @Test
    void serviceItselfIsNotTransactional() {
        assertThat(UserUpdateService.class.isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class))
                .isFalse();
    }

    /** ADR 0027 điểm 3: tra user đích (404) rồi tự cập nhật (403) trước khi controller đọc body; không ghi gì. */
    @Test
    void requireUpdatableChecksExistenceThenSelf() {
        when(users.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(mock(User.class)));
        service.requireUpdatable(actor, id);

        when(users.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.requireUpdatable(actor, id)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);

        when(users.findByIdAndDeletedAtIsNull(actor)).thenReturn(Optional.of(mock(User.class)));
        assertThatThrownBy(() -> service.requireUpdatable(actor, actor)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.SELF_UPDATE_NOT_ALLOWED);
    }

    /** 404 đến trước 403 tự cập nhật: id của chính mình mà không có dòng (xóa mềm) → 404. */
    @Test
    void notFoundBeatsSelfUpdate() {
        when(users.findByIdAndDeletedAtIsNull(actor)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireUpdatable(actor, actor)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);
    }

    /** Lỗi hạ tầng ở bước tra user cũng thành 503, log không lộ chi tiết. */
    @Test
    void requireUpdatableMapsInfrastructureFailureTo503() {
        when(users.findByIdAndDeletedAtIsNull(id)).thenThrow(new DataAccessResourceFailureException("password=hunter2"));

        assertThatThrownBy(() -> service.requireUpdatable(actor, id)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
    }

    /** Bước kiểm trước cũng khai báo quyền user:update (lớp phòng thủ thứ hai). */
    @Test
    void requireUpdatableDeclaresPermission() throws Exception {
        PreAuthorize pre = UserUpdateService.class.getMethod("requireUpdatable", UUID.class, UUID.class)
                .getAnnotation(PreAuthorize.class);

        assertThat(pre).isNotNull();
        assertThat(pre.value()).isEqualTo("hasAuthority('" + PermissionCode.USER_UPDATE.getCode() + "')");
    }
}
