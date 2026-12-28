package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** Đơn vị cho {@link LastAdminGuard} (ticket 0040, ADR 0026 điểm 9): khóa trước rồi mới đếm; 0 ADMIN khác → 409. UU-36, 37. */
class LastAdminGuardTest {

    private final UserRepository users = mock(UserRepository.class);
    private final LastAdminGuard guard = new LastAdminGuard(users);
    private final UUID target = UUID.randomUUID();

    /** UU-36: không còn ADMIN ACTIVE nào khác → LAST_ACTIVE_ADMIN_PROTECTED (409). */
    @Test
    void rejectsWhenNoOtherActiveAdmin() {
        when(users.countActiveAdminsExcluding(target)).thenReturn(0L);

        assertThatThrownBy(() -> guard.requireAnotherActiveAdmin(target)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
    }

    /** UU-37: còn ít nhất một ADMIN ACTIVE khác → qua. */
    @Test
    void allowsWhenAnotherActiveAdminExists() {
        when(users.countActiveAdminsExcluding(target)).thenReturn(1L);

        assertThatCode(() -> guard.requireAnotherActiveAdmin(target)).doesNotThrowAnyException();
    }

    /** UU-38: phải khóa advisory TRƯỚC khi đếm (đếm sau khóa mới thấy kết quả đã commit của request đồng thời). */
    @Test
    void locksBeforeCounting() {
        when(users.countActiveAdminsExcluding(target)).thenReturn(2L);

        guard.requireAnotherActiveAdmin(target);

        InOrder order = inOrder(users);
        order.verify(users).lockAdminInvariant(LastAdminGuard.LOCK_KEY);
        order.verify(users).countActiveAdminsExcluding(target);
        assertThat(LastAdminGuard.LOCK_KEY).isNotZero();
    }
}
