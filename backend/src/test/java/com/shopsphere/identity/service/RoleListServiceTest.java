package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.RoleResponse;
import com.shopsphere.identity.mapper.RoleMapper;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.RoleSummary;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.annotation.Transactional;

/** Đơn vị cho {@link RoleListService} và {@link RoleListReader} (ticket 0043, ADR 0029): trả đúng danh sách, rỗng thì rỗng, 503, quyền, transaction chỉ đọc. XR-01, 08, 23. */
class RoleListServiceTest {

    private final RoleListReader reader = mock(RoleListReader.class);
    private final RoleListService service = new RoleListService(reader);

    private RoleResponse role(String code) {
        Instant t = Instant.parse("2026-12-20T08:30:00Z");
        return new RoleResponse(UUID.randomUUID(), code, code, null, true, true, t, t);
    }

    /** Service trả nguyên danh sách của reader, giữ thứ tự. */
    @Test
    void returnsReaderResultInOrder() {
        when(reader.readAll()).thenReturn(List.of(role("CUSTOMER"), role("STAFF"), role("ADMIN")));

        assertThat(service.list()).extracting(RoleResponse::code).containsExactly("CUSTOMER", "STAFF", "ADMIN");
    }

    /** XR-08: không có vai trò → danh sách rỗng, không ném lỗi. */
    @Test
    void emptyIsEmptyList() {
        when(reader.readAll()).thenReturn(List.of());

        assertThat(service.list()).isEmpty();
    }

    /** Lỗi hạ tầng tạm thời của DB → 503 SERVICE_UNAVAILABLE. */
    @Test
    void transientInfrastructureErrorsBecome503() {
        for (RuntimeException e : List.<RuntimeException>of(new CannotCreateTransactionException("x"),
                new DataAccessResourceFailureException("x"), new QueryTimeoutException("x"))) {
            org.mockito.Mockito.doThrow(e).when(reader).readAll();

            assertThatThrownBy(service::list).isInstanceOf(ApiException.class)
                    .extracting(t -> ((ApiException) t).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    /** Lỗi bất ngờ khác không bị nuốt (thành 500 ở handler chung). */
    @Test
    void unexpectedErrorsPropagate() {
        when(reader.readAll()).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(service::list).isInstanceOf(IllegalStateException.class);
    }

    /** Quyền theo mã chuỗi phải khớp PermissionCode.ROLE_READ; service không @Transactional, reader chỉ đọc. */
    @Test
    void preAuthorizeMatchesPermissionCodeAndReaderIsReadOnly() throws Exception {
        PreAuthorize pre = RoleListService.class.getMethod("list").getAnnotation(PreAuthorize.class);
        assertThat(pre.value()).isEqualTo("hasAuthority('" + com.shopsphere.identity.domain.PermissionCode.ROLE_READ.getCode() + "')");
        assertThat(RoleListService.class.isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(RoleListReader.class.getMethod("readAll").getAnnotation(Transactional.class).readOnly()).isTrue();
    }

    /** XR-23: reader chỉ gọi đúng một truy vấn danh sách và chỉ chạm RoleRepository. */
    @Test
    void readerUsesSingleRepositoryCall() {
        RoleRepository roles = mock(RoleRepository.class);
        RoleSummary s = new RoleSummary(UUID.randomUUID(), "ADMIN", "Admin", null, true, true, Instant.EPOCH, Instant.EPOCH);
        when(roles.findAllSummaries()).thenReturn(List.of(s));
        RoleListReader real = new RoleListReader(roles, Mappers.getMapper(RoleMapper.class));

        assertThat(real.readAll()).hasSize(1);
        verify(roles).findAllSummaries();
        org.mockito.Mockito.verifyNoMoreInteractions(roles);
    }
}
