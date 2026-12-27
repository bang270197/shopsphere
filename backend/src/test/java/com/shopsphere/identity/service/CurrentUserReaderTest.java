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
import com.shopsphere.identity.dto.CurrentUserResponse;
import com.shopsphere.identity.mapper.CurrentUserMapperImpl;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đơn vị cho {@link CurrentUserReader} (ticket 0033, ADR 0021): quyết định 401/403/200 theo bản ghi, vai trò lấy từ
 * repository. Ánh xạ ME-01, ME-08..12, ME-15.
 */
class CurrentUserReaderTest {

    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final CurrentUserReader reader = new CurrentUserReader(users, roles,
            new CurrentUserMapperImpl());
    private final UUID userId = UUID.randomUUID();

    private User user(UserStatus status, Instant deletedAt) {
        User u = new User("customer01", "customer01@example.com", "h", "Nguyễn Văn A", "0912345678");
        ReflectionTestUtils.setField(u, "status", status);
        ReflectionTestUtils.setField(u, "deletedAt", deletedAt);
        when(users.findByIdIncludingDeleted(userId)).thenReturn(Optional.of(u));
        return u;
    }

    private void assertFails(ErrorCode code) {
        assertThatThrownBy(() -> reader.read(userId)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(code);
    }

    /** ME-01: ACTIVE chưa xóa → trả hồ sơ với vai trò của repository (đã sắp xếp). */
    @Test
    void activeUserReturnsProfileWithRoles() {
        user(UserStatus.ACTIVE, null);
        when(roles.findEffectiveCodesByUserId(userId)).thenReturn(List.of("CUSTOMER", "STAFF"));

        CurrentUserResponse r = reader.read(userId);

        assertThat(r.username()).isEqualTo("customer01");
        assertThat(r.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(r.roles()).containsExactly("CUSTOMER", "STAFF");
    }

    /** ME-15: không có vai trò → rỗng. */
    @Test
    void noRolesIsEmptyList() {
        user(UserStatus.ACTIVE, null);
        when(roles.findEffectiveCodesByUserId(userId)).thenReturn(List.of());

        assertThat(reader.read(userId).roles()).isEmpty();
    }

    /** ME-08: không có bản ghi → INVALID_ACCESS_TOKEN (không phải not found), không tra vai trò. */
    @Test
    void unknownUserIsInvalidAccessToken() {
        when(users.findByIdIncludingDeleted(userId)).thenReturn(Optional.empty());

        assertFails(ErrorCode.INVALID_ACCESS_TOKEN);
        verify(roles, never()).findEffectiveCodesByUserId(userId);
    }

    /** ME-09, ME-10: LOCKED và DISABLED → ACCOUNT_NOT_ACTIVE, không tra vai trò. */
    @Test
    void lockedAndDisabledAreNotActive() {
        for (UserStatus status : new UserStatus[] {UserStatus.LOCKED, UserStatus.DISABLED}) {
            user(status, null);
            assertFails(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
        verify(roles, never()).findEffectiveCodesByUserId(userId);
    }

    /** ME-11: đã xóa mềm, bất kể status → ACCOUNT_NOT_ACTIVE. */
    @Test
    void softDeletedIsNotActiveForAnyStatus() {
        for (UserStatus status : UserStatus.values()) {
            user(status, Instant.parse("2026-12-24T00:00:00Z"));
            assertFails(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
    }

    /** ME-12: khóa do đăng nhập sai (status LOCKED + lockedUntil tương lai, như {@code recordFailedAttempt}) → ACCOUNT_NOT_ACTIVE. */
    @Test
    void lockedByLoginFailuresIsNotActive() {
        User u = user(UserStatus.LOCKED, null);
        ReflectionTestUtils.setField(u, "lockedUntil", Instant.now().plus(Duration.ofHours(1)));

        assertFails(ErrorCode.ACCOUNT_NOT_ACTIVE);
        verify(roles, never()).findEffectiveCodesByUserId(userId);
    }

    /** Đọc nằm trong một transaction chỉ đọc (user và vai trò nhất quán). */
    @Test
    void readIsReadOnlyTransactional() throws Exception {
        Transactional tx = CurrentUserReader.class.getMethod("read", UUID.class).getAnnotation(Transactional.class);

        assertThat(tx).isNotNull();
        assertThat(tx.readOnly()).isTrue();
    }
}
