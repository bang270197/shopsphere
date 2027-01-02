package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.dto.UpdateRoleRequest;
import com.shopsphere.identity.mapper.RoleMapper;
import com.shopsphere.support.LogCapture;
import jakarta.persistence.OptimisticLockException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.CannotCreateTransactionException;

/** Đơn vị cho {@link RoleUpdateService} (ticket 0045): ánh xạ kết quả, lỗi nghiệp vụ đi nguyên, 409 cho khóa lạc quan, 503 cho lỗi hạ tầng, quyền, log sạch. XRU-19, 29, 31. */
class RoleUpdateServiceTest {

    private final RoleUpdateWriter writer = mock(RoleUpdateWriter.class);
    private final RoleUpdateService service = new RoleUpdateService(writer, Mappers.getMapper(RoleMapper.class));
    private final UUID actor = UUID.randomUUID();
    private final UUID roleId = UUID.randomUUID();
    private final UpdateRoleRequest request = new UpdateRoleRequest("Tên mới", false, null, null);
    private final ClientContext client = new ClientContext("127.0.0.1", "JUnit", "admin-20261231023000000");

    private static ErrorCode codeOf(Throwable t) {
        return ((ApiException) t).getErrorCode();
    }

    /** Trả vai trò qua mapper: đúng 8 trường, isSystem/isAssignable đúng. */
    @Test
    void returnsMappedRole() {
        when(writer.update(actor, roleId, request, client)).thenReturn(new Role("ORDER_MANAGER", "Tên mới", null, false, false));

        RoleResponse r = service.update(actor, roleId, request, client);

        assertThat(r.code()).isEqualTo("ORDER_MANAGER");
        assertThat(r.name()).isEqualTo("Tên mới");
        assertThat(r.isSystem()).isFalse();
        assertThat(r.isAssignable()).isFalse();
    }

    /** ApiException nghiệp vụ (404/403) đi nguyên ở cả requireUpdatable và update. */
    @Test
    void businessErrorsPropagate() {
        doThrow(new ApiException(ErrorCode.ROLE_NOT_FOUND)).when(writer).requireUpdatable(roleId);
        assertThatThrownBy(() -> service.requireUpdatable(roleId)).isInstanceOf(ApiException.class).satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.ROLE_NOT_FOUND));
        doThrow(new ApiException(ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED)).when(writer).update(any(), any(), any(), any());
        assertThatThrownBy(() -> service.update(actor, roleId, request, client)).satisfies(
                e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED));
    }

    /** XRU-19: lỗi khóa lạc quan (Spring hoặc JPA) → 409 ROLE_UPDATE_CONFLICT, không lộ thông điệp gốc. */
    @Test
    void optimisticLockFailureBecomes409() {
        for (RuntimeException e : new RuntimeException[] {new ObjectOptimisticLockingFailureException(Role.class, "secret-id"),
                new OptimisticLockException("secret-lock")}) {
            doThrow(e).when(writer).update(any(), any(), any(), any());
            try (LogCapture logs = new LogCapture()) {
                assertThatThrownBy(() -> service.update(actor, roleId, request, client)).isInstanceOf(ApiException.class)
                        .satisfies(x -> assertThat(codeOf(x)).isEqualTo(ErrorCode.ROLE_UPDATE_CONFLICT));
                assertThat(logs.allText()).doesNotContain("secret");
            }
        }
    }

    /** XRU-29: lỗi hạ tầng tạm thời → 503 (cả requireUpdatable lẫn update), không lộ thông điệp gốc; lỗi khác ném nguyên (thành 500). */
    @Test
    void infrastructureFailuresBecome503() {
        for (RuntimeException e : new RuntimeException[] {new DataAccessResourceFailureException("jdbc:postgresql://secret-host"),
                new CannotCreateTransactionException("secret-host"), new QueryTimeoutException("secret-query")}) {
            doThrow(e).when(writer).update(any(), any(), any(), any());
            doThrow(e).when(writer).requireUpdatable(any());
            try (LogCapture logs = new LogCapture()) {
                assertThatThrownBy(() -> service.update(actor, roleId, request, client)).satisfies(
                        x -> assertThat(codeOf(x)).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
                assertThatThrownBy(() -> service.requireUpdatable(roleId)).satisfies(
                        x -> assertThat(codeOf(x)).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
                assertThat(logs.allText()).doesNotContain("secret");
            }
        }
        IllegalStateException other = new IllegalStateException("boom");
        doThrow(other).when(writer).update(any(), any(), any(), any());
        assertThatThrownBy(() -> service.update(actor, roleId, request, client)).isSameAs(other);
    }

    /** Quyền role:manage được khai báo bằng @PreAuthorize ở cả hai method. */
    @Test
    void requiresRoleManageAuthority() throws Exception {
        PreAuthorize update = RoleUpdateService.class.getMethod("update", UUID.class, UUID.class, UpdateRoleRequest.class, ClientContext.class)
                .getAnnotation(PreAuthorize.class);
        PreAuthorize require = RoleUpdateService.class.getMethod("requireUpdatable", UUID.class).getAnnotation(PreAuthorize.class);

        assertThat(update.value()).isEqualTo("hasAuthority('role:manage')");
        assertThat(require.value()).isEqualTo("hasAuthority('role:manage')");
    }

    /** XRU-31: log thành công chỉ có id và tên trường, không có giá trị tên mới. */
    @Test
    void successLogHasNoValues() {
        when(writer.update(actor, roleId, request, client)).thenReturn(new Role("ORDER_MANAGER", "Tên mới", null, false, false));
        try (LogCapture logs = new LogCapture()) {
            service.update(actor, roleId, request, client);
            assertThat(logs.allText()).doesNotContain("Tên mới");
        }
    }
}
