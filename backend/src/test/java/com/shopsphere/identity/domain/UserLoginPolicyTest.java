package com.shopsphere.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Unit test thuần cho chính sách khóa của đăng nhập (ticket 0031, ADR 0019 điểm 2 và 14): lần sai thứ N chuyển
 * {@code LOCKED}, mở khóa lazy khi hết hạn. Thời gian là {@link Instant} cố định, không {@code sleep}. Ánh xạ TC-19,
 * TC-20, TC-23, TC-24, TC-26, TC-27.
 */
class UserLoginPolicyTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
    private static final Duration LOCK_FOR = Duration.ofMinutes(15);

    /** Người dùng ACTIVE mới với dữ liệu giả. */
    private static User newUser() {
        return new User("alice", "a@x.com", "hash", "Nguyễn Thị Alice", "0912345678");
    }

    /** TC-19: bốn lần sai đầu tăng bộ đếm 1..4, vẫn ACTIVE, chưa có mốc khóa, không báo khóa. */
    @Test
    void firstFourFailuresOnlyIncrementCounter() {
        User user = newUser();
        for (int i = 1; i <= 4; i++) {
            assertThat(user.recordFailedAttempt(NOW, 5, LOCK_FOR)).as("lần %d", i).isFalse();
            assertThat(user.getFailedLoginAttempts()).isEqualTo(i);
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(user.getLockedUntil()).isNull();
        }
    }

    /** TC-20: lần sai thứ 5 chuyển LOCKED, đặt hạn khóa now+15 phút, giữ bộ đếm = 5 và báo đã khóa. */
    @Test
    void fifthFailureLocksForFifteenMinutesAndKeepsCounter() {
        User user = newUser();
        for (int i = 0; i < 4; i++) {
            user.recordFailedAttempt(NOW, 5, LOCK_FOR);
        }

        boolean locked = user.recordFailedAttempt(NOW, 5, LOCK_FOR);

        assertThat(locked).isTrue();
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(LOCK_FOR));
        assertThat(user.isTemporarilyLocked(NOW)).isTrue();
    }

    /** Tham số sai (ngưỡng không dương, thời gian khóa không dương) ném lỗi và không đổi trạng thái. */
    @Test
    void invalidArgumentsAreRejectedWithoutChangingState() {
        User user = newUser();
        assertThatThrownBy(() -> user.recordFailedAttempt(NOW, 0, LOCK_FOR)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.recordFailedAttempt(NOW, 5, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.recordFailedAttempt(NOW, 5, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    /** TC-23: hết hạn khóa thì mở khóa: ACTIVE, bộ đếm 0, mốc khóa rỗng, trả true. */
    @Test
    void unlockIfExpiredUnlocksAfterDeadline() {
        User user = lockedAt(NOW);

        assertThat(user.unlockIfExpired(NOW.plus(LOCK_FOR).plusSeconds(1))).isTrue();

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
    }

    /** TC-26: đúng tại mốc {@code lockedUntil} coi là hết khóa (theo {@code <=}); một mili-giây trước thì chưa. */
    @Test
    void unlockBoundaryIsInclusive() {
        User user = lockedAt(NOW);
        Instant deadline = NOW.plus(LOCK_FOR);

        assertThat(user.unlockIfExpired(deadline.minusMillis(1))).isFalse();
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.unlockIfExpired(deadline)).isTrue();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    /** Gọi lại khi đã mở: trả false, không đổi gì (idempotent, mỗi lần khóa chỉ mở một lần). */
    @Test
    void unlockIsIdempotent() {
        User user = lockedAt(NOW);
        Instant later = NOW.plus(LOCK_FOR).plusSeconds(1);
        assertThat(user.unlockIfExpired(later)).isTrue();
        assertThat(user.unlockIfExpired(later)).isFalse();
    }

    /** TC-27: DISABLED không bao giờ tự mở, kể cả khi có mốc khóa đã quá hạn. */
    @Test
    void disabledNeverAutoUnlocks() {
        User user = lockedAt(NOW);
        user.disable();

        assertThat(user.unlockIfExpired(NOW.plus(Duration.ofDays(1)))).isFalse();
        assertThat(user.getStatus()).isEqualTo(UserStatus.DISABLED);
    }

    /** LOCKED do ADMIN khóa tay (không có mốc hết khóa) không tự mở. */
    @Test
    void manualAdminLockDoesNotAutoUnlock() {
        User user = newUser();
        user.lock();

        assertThat(user.unlockIfExpired(NOW.plus(Duration.ofDays(30)))).isFalse();
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
    }

    /** TC-24: sau khi mở khóa, một lần sai bắt đầu lại từ 1. */
    @Test
    void counterRestartsFromOneAfterUnlock() {
        User user = lockedAt(NOW);
        Instant later = NOW.plus(LOCK_FOR).plusSeconds(1);
        user.unlockIfExpired(later);

        assertThat(user.recordFailedAttempt(later, 5, LOCK_FOR)).isFalse();
        assertThat(user.getFailedLoginAttempts()).isEqualTo(1);
    }

    /** TC-25: đăng nhập thành công (hành vi có sẵn) đưa bộ đếm về 0 và ghi mốc đăng nhập. */
    @Test
    void successResetsCounter() {
        User user = newUser();
        user.recordFailedAttempt(NOW, 5, LOCK_FOR);
        user.recordFailedAttempt(NOW, 5, LOCK_FOR);

        user.recordLoginSuccess(NOW);

        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLastLoginAt()).isEqualTo(NOW);
    }

    /** {@code isLockedOut}: ACTIVE không khóa thì false; LOCKED (tự động hay khóa tay) thì true. */
    @Test
    void isLockedOutCoversStatusLockedAndActiveLockWindow() {
        assertThat(newUser().isLockedOut(NOW)).isFalse();
        assertThat(lockedAt(NOW).isLockedOut(NOW)).isTrue();
        User manual = newUser();
        manual.lock();
        assertThat(manual.isLockedOut(NOW)).isTrue();
        User legacy = newUser();
        legacy.recordLoginFailure(NOW, 1, LOCK_FOR); // API cũ recordLoginFailure (không còn dùng bởi login): ACTIVE + lockedUntil tương lai
        assertThat(legacy.isLockedOut(NOW)).isTrue();
    }

    /** Người dùng đã bị khóa 5 lần tại {@code at}. */
    private static User lockedAt(Instant at) {
        User user = newUser();
        for (int i = 0; i < 5; i++) {
            user.recordFailedAttempt(at, 5, LOCK_FOR);
        }
        return user;
    }
}
