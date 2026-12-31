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
import com.shopsphere.identity.dto.CreateRoleRequest;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.mapper.RoleMapper;
import com.shopsphere.support.LogCapture;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.CannotCreateTransactionException;

/** Đơn vị cho {@link RoleCreateService} (ticket 0044): kết quả đi nguyên, lỗi nghiệp vụ đi nguyên, 503 cho lỗi hạ tầng, quyền khai báo đúng, log sạch. XC-24, XC-35. */
class RoleCreateServiceTest {

    private final RoleCreateWriter writer = mock(RoleCreateWriter.class);
    private final RoleCreateService service = new RoleCreateService(writer, Mappers.getMapper(RoleMapper.class));
    private final UUID actor = UUID.randomUUID();
    private final CreateRoleRequest request = new CreateRoleRequest("ORDER_MANAGER", "Order Manager", null);
    private final ClientContext client = new ClientContext("127.0.0.1", "JUnit", "admin-20261231023000000");

    /** Trả vai trò đã lưu qua mapper: isSystem=false, isAssignable=true, mã đúng. */
    @Test
    void returnsMappedRole() {
        when(writer.create(actor, request, client)).thenReturn(new Role("ORDER_MANAGER", "Order Manager", null, false, true));

        RoleResponse r = service.create(actor, request, client);

        assertThat(r.code()).isEqualTo("ORDER_MANAGER");
        assertThat(r.name()).isEqualTo("Order Manager");
        assertThat(r.isSystem()).isFalse();
        assertThat(r.isAssignable()).isTrue();
    }

    /** ApiException nghiệp vụ (409) đi nguyên vẹn. */
    @Test
    void businessErrorPropagates() {
        doThrow(new ApiException(ErrorCode.ROLE_CODE_ALREADY_EXISTS)).when(writer).create(any(), any(), any());

        assertThatThrownBy(() -> service.create(actor, request, client)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.ROLE_CODE_ALREADY_EXISTS);
    }

    /** XC-24: lỗi hạ tầng tạm thời → 503, không lộ thông điệp gốc ở log; lỗi khác ném nguyên (thành 500). */
    @Test
    void infrastructureFailuresBecome503() {
        for (RuntimeException e : new RuntimeException[] {new DataAccessResourceFailureException("jdbc:postgresql://secret-host"),
                new CannotCreateTransactionException("secret-host"), new QueryTimeoutException("secret-query")}) {
            doThrow(e).when(writer).create(any(), any(), any());
            try (LogCapture logs = new LogCapture()) {
                assertThatThrownBy(() -> service.create(actor, request, client)).isInstanceOf(ApiException.class)
                        .extracting(x -> ((ApiException) x).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
                assertThat(logs.allText()).doesNotContain("secret");
            }
        }
        IllegalStateException other = new IllegalStateException("boom");
        doThrow(other).when(writer).create(any(), any(), any());
        assertThatThrownBy(() -> service.create(actor, request, client)).isSameAs(other);
    }

    /** Quyền role:manage được khai báo bằng @PreAuthorize. */
    @Test
    void requiresRoleManageAuthority() throws Exception {
        PreAuthorize pre = RoleCreateService.class.getMethod("create", UUID.class, CreateRoleRequest.class, ClientContext.class)
                .getAnnotation(PreAuthorize.class);

        assertThat(pre.value()).isEqualTo("hasAuthority('role:manage')");
    }
}
