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
import com.shopsphere.identity.dto.DeleteRoleResponse;
import com.shopsphere.support.LogCapture;
import jakarta.persistence.OptimisticLockException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Đơn vị cho {@link RoleDeleteService} (ticket 0046): kết quả đi nguyên, lỗi nghiệp vụ đi nguyên, lỗi đồng thời xác định được → 409
 * {@code ROLE_DELETE_CONFLICT}, lỗi hạ tầng tạm thời → 503, lỗi DB khác KHÔNG bị đổi thành conflict, quyền, log sạch. XRD-22, 33, 35.
 */
class RoleDeleteServiceTest {

    private final RoleDeleteWriter writer = mock(RoleDeleteWriter.class);
    private final RoleDeleteService service = new RoleDeleteService(writer);
    private final UUID actor = UUID.randomUUID();
    private final UUID roleId = UUID.randomUUID();
    private final ClientContext client = new ClientContext("127.0.0.1", "JUnit", "admin-20270102023000000");

    private static ErrorCode codeOf(Throwable t) {
        return ((ApiException) t).getErrorCode();
    }

    /** Kết quả của writer đi nguyên. */
    @Test
    void returnsWriterResult() {
        DeleteRoleResponse expected = DeleteRoleResponse.of(roleId, Instant.parse("2027-01-02T03:04:05.678Z"));
        when(writer.delete(actor, roleId, client)).thenReturn(expected);

        assertThat(service.delete(actor, roleId, client)).isSameAs(expected);
        assertThat(expected.deleted()).isTrue();
    }

    /** 404, 403 system, 409 in use đi nguyên (không bị đổi thành conflict hay 503). */
    @Test
    void businessErrorsPropagate() {
        for (ErrorCode code : new ErrorCode[] {ErrorCode.ROLE_NOT_FOUND, ErrorCode.SYSTEM_ROLE_DELETION_NOT_ALLOWED, ErrorCode.ROLE_IN_USE}) {
            doThrow(new ApiException(code)).when(writer).delete(any(), any(), any());
            assertThatThrownBy(() -> service.delete(actor, roleId, client)).isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(codeOf(e)).isEqualTo(code));
        }
    }

    /** Hết thời gian chờ khóa, deadlock, khóa lạc quan → 409 ROLE_DELETE_CONFLICT. */
    @Test
    void identifiableConcurrencyFailuresAreDeleteConflict() {
        RuntimeException[] failures = {new CannotAcquireLockException("55P03 secret"), new DeadlockLoserDataAccessException("40P01", null),
                new ObjectOptimisticLockingFailureException(Object.class, "id"), new OptimisticLockException("x")};
        for (RuntimeException failure : failures) {
            doThrow(failure).when(writer).delete(any(), any(), any());
            assertThatThrownBy(() -> service.delete(actor, roleId, client)).isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(codeOf(e)).as(failure.getClass().getSimpleName()).isEqualTo(ErrorCode.ROLE_DELETE_CONFLICT));
        }
    }

    /** Lỗi hạ tầng tạm thời → 503; lỗi DB khác (ví dụ vi phạm ràng buộc) ném nguyên để thành 500, không thành conflict. */
    @Test
    void infrastructureIs503AndOtherDatabaseErrorsAreNotConflicts() {
        for (RuntimeException failure : new RuntimeException[] {new CannotCreateTransactionException("jdbc:secret"),
                new DataAccessResourceFailureException("down"), new QueryTimeoutException("slow")}) {
            doThrow(failure).when(writer).delete(any(), any(), any());
            assertThatThrownBy(() -> service.delete(actor, roleId, client)).isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(codeOf(e)).as(failure.getClass().getSimpleName()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
        }
        DataIntegrityViolationException other = new DataIntegrityViolationException("forced failure");
        doThrow(other).when(writer).delete(any(), any(), any());
        assertThatThrownBy(() -> service.delete(actor, roleId, client)).isSameAs(other);
    }

    /** Phương thức yêu cầu role:manage (lớp phòng thủ thứ hai). */
    @Test
    void requiresRoleManage() throws Exception {
        PreAuthorize pre = RoleDeleteService.class.getMethod("delete", UUID.class, UUID.class, ClientContext.class)
                .getAnnotation(PreAuthorize.class);
        assertThat(pre.value()).isEqualTo("hasAuthority('role:manage')");
    }

    /** Log lỗi chỉ có loại exception và id, không có thông điệp hạ tầng. */
    @Test
    void logsDoNotLeakInfrastructureMessages() {
        try (LogCapture logs = new LogCapture()) {
            doThrow(new CannotCreateTransactionException("jdbc:postgresql://secret-host password=hunter2")).when(writer).delete(any(), any(), any());
            assertThatThrownBy(() -> service.delete(actor, roleId, client)).isInstanceOf(ApiException.class);
            doThrow(new CannotAcquireLockException("hunter2 select * from identity.roles")).when(writer).delete(any(), any(), any());
            assertThatThrownBy(() -> service.delete(actor, roleId, client)).isInstanceOf(ApiException.class);

            assertThat(logs.allText()).doesNotContain("hunter2").doesNotContain("secret-host").doesNotContain("select ");
        }
    }
}
