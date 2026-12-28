package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.UserDetailResponse;
import com.shopsphere.identity.mapper.UserDetailMapperImpl;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/** Đơn vị cho {@link UserDetailReader} (ticket 0039, ADR 0025): 404 khi không có bản ghi chưa xóa, vai trò từ DB, transaction chỉ đọc. UD-01..03, 10..13. */
class UserDetailReaderTest {

    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final UserDetailReader reader = new UserDetailReader(users, roles, new UserDetailMapperImpl());
    private final UUID id = UUID.randomUUID();

    private User user(UserStatus status) {
        User u = new User("customer01", "customer01@example.com", "h", "Nguyễn Văn A", "0912345678");
        ReflectionTestUtils.setField(u, "id", id);
        ReflectionTestUtils.setField(u, "status", status);
        when(users.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(u));
        return u;
    }

    /** UD-01, UD-12: có bản ghi → trả chi tiết với vai trò của repository (đã sắp xếp). */
    @Test
    void returnsDetailWithRoles() {
        user(UserStatus.ACTIVE);
        when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of("CUSTOMER", "STAFF"));

        UserDetailResponse r = reader.read(id);

        assertThat(r.id()).isEqualTo(id);
        assertThat(r.username()).isEqualTo("customer01");
        assertThat(r.roles()).containsExactly("CUSTOMER", "STAFF");
    }

    /** UD-02, UD-03: LOCKED và DISABLED không phải lỗi, status giữ nguyên theo cột. */
    @Test
    void lockedAndDisabledAreReturned() {
        for (UserStatus status : new UserStatus[] {UserStatus.LOCKED, UserStatus.DISABLED}) {
            user(status);
            when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of());

            assertThat(reader.read(id).status()).isEqualTo(status);
        }
    }

    /** UD-10, UD-11: không có bản ghi chưa xóa (không tồn tại hoặc xóa mềm) → 404 USER_NOT_FOUND và không tra vai trò. */
    @Test
    void missingUserIs404AndSkipsRoleQuery() {
        when(users.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reader.read(id)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);
        verify(roles, never()).findEffectiveCodesByUserId(id);
    }

    /** UD-13: không có vai trò hiệu lực → roles rỗng. */
    @Test
    void noRolesIsEmptyList() {
        user(UserStatus.ACTIVE);
        when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of());

        assertThat(reader.read(id).roles()).isEmpty();
    }

    /** Việc đọc chạy trong một transaction chỉ đọc. */
    @Test
    void readIsReadOnlyTransactional() throws Exception {
        Transactional tx = UserDetailReader.class.getMethod("read", UUID.class).getAnnotation(Transactional.class);

        assertThat(tx).isNotNull();
        assertThat(tx.readOnly()).isTrue();
    }
}
