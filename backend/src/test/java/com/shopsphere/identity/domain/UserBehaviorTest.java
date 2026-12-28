package com.shopsphere.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * Unit test thuần (không DB) cho hành vi nghiệp vụ của {@link User}: tạo, hồ sơ, khóa tạm do đăng nhập sai,
 * trạng thái do ADMIN đặt, đổi mật khẩu và {@code toString()}. Thời gian dùng {@link Instant} cố định.
 * Ánh xạ test case của ticket 0025: TC-11..TC-24.
 */
class UserBehaviorTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Duration LOCK_FOR = Duration.ofMinutes(15);

    /** Tạo một người dùng hợp lệ với dữ liệu giả. */
    private static User newUser() {
        return new User("alice", "a@x.com", "x", "Nguyễn Thị Alice", "0912345678");
    }

    /** TC-11: người dùng mới ACTIVE, bộ đếm 0, không khóa, chưa có giới tính/ngày sinh. */
    @Test
    void newUserHasDefaults() {
        User user = newUser();

        assertThat(user.getUsername()).isEqualTo("alice");
        assertThat(user.getEmail()).isEqualTo("a@x.com");
        assertThat(user.getPasswordHash()).isEqualTo("x");
        assertThat(user.getFullName()).isEqualTo("Nguyễn Thị Alice");
        assertThat(user.getPhone()).isEqualTo("0912345678");
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
        assertThat(user.getGender()).isNull();
        assertThat(user.getBirthDate()).isNull();
    }

    /** TC-11: tham số bắt buộc null thì ném NullPointerException. */
    @Test
    void constructorRejectsNulls() {
        assertThatThrownBy(() -> new User(null, "a@x.com", "x", "A", "0912345678"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new User("a", null, "x", "A", "0912345678"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new User("a", "a@x.com", null, "A", "0912345678"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new User("a", "a@x.com", "x", null, "0912345678"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new User("a", "a@x.com", "x", "A", null)).isInstanceOf(NullPointerException.class);
    }

    /** TC-12: updateProfile đổi bốn trường; giới tính và ngày sinh nhận null. */
    @Test
    void updateProfileChangesFourFieldsAndAllowsNulls() {
        User user = newUser();

        user.updateProfile("Tên Mới", "0987654321", Gender.FEMALE, LocalDate.of(1990, 5, 20));
        assertThat(user.getFullName()).isEqualTo("Tên Mới");
        assertThat(user.getPhone()).isEqualTo("0987654321");
        assertThat(user.getGender()).isEqualTo(Gender.FEMALE);
        assertThat(user.getBirthDate()).isEqualTo(LocalDate.of(1990, 5, 20));

        user.updateProfile("Tên Mới", "0987654321", null, null);
        assertThat(user.getGender()).isNull();
        assertThat(user.getBirthDate()).isNull();
    }

    /** TC-12: họ tên và số điện thoại bắt buộc, null thì từ chối và không đổi gì. */
    @Test
    void updateProfileRejectsNullRequiredFields() {
        User user = newUser();

        assertThatThrownBy(() -> user.updateProfile(null, "0987654321", null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> user.updateProfile("A", null, null, null)).isInstanceOf(NullPointerException.class);
        assertThat(user.getFullName()).isEqualTo("Nguyễn Thị Alice");
        assertThat(user.getPhone()).isEqualTo("0912345678");
    }

    /** TC-13: bốn lần sai đầu chưa khóa, bộ đếm tăng 1..4, status vẫn ACTIVE. */
    @Test
    void failuresBelowThresholdDoNotLock() {
        User user = newUser();

        for (int i = 1; i <= 4; i++) {
            assertThat(user.recordLoginFailure(NOW, 5, LOCK_FOR)).isFalse();
            assertThat(user.getFailedLoginAttempts()).isEqualTo(i);
            assertThat(user.getLockedUntil()).isNull();
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }
    }

    /** TC-14: lần sai thứ 5 khóa tạm đến now + 15 phút, bộ đếm về 0, status vẫn ACTIVE. */
    @Test
    void fifthFailureLocksTemporarily() {
        User user = newUser();
        for (int i = 0; i < 4; i++) {
            user.recordLoginFailure(NOW, 5, LOCK_FOR);
        }

        assertThat(user.recordLoginFailure(NOW, 5, LOCK_FOR)).isTrue();
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(LOCK_FOR));
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    /** TC-15: đang khóa tạm thì không đăng nhập được; đúng mốc hết khóa và sau đó thì được. */
    @Test
    void temporaryLockExpiresNaturally() {
        User user = newUser();
        user.recordLoginFailure(NOW, 1, LOCK_FOR);
        Instant until = NOW.plus(LOCK_FOR);

        assertThat(user.isTemporarilyLocked(until.minusSeconds(1))).isTrue();
        assertThat(user.canLogin(until.minusSeconds(1))).isFalse();
        assertThat(user.isTemporarilyLocked(until)).isFalse();
        assertThat(user.canLogin(until)).isTrue();
        assertThat(user.canLogin(until.plusSeconds(1))).isTrue();
    }

    /** TC-16: đăng nhập thành công ghi mốc, xóa bộ đếm và khóa tạm. */
    @Test
    void loginSuccessResetsCounters() {
        User user = newUser();
        for (int i = 0; i < 3; i++) {
            user.recordLoginFailure(NOW, 5, LOCK_FOR);
        }

        user.recordLoginSuccess(NOW);

        assertThat(user.getLastLoginAt()).isEqualTo(NOW);
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
    }

    /** TC-17: ngưỡng 1 thì khóa ngay lần sai đầu tiên. */
    @Test
    void thresholdOneLocksOnFirstFailure() {
        User user = newUser();

        assertThat(user.recordLoginFailure(NOW, 1, LOCK_FOR)).isTrue();
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(LOCK_FOR));
    }

    /** TC-18: tham số không hợp lệ bị từ chối và trạng thái không đổi. */
    @Test
    void recordLoginFailureRejectsInvalidArguments() {
        User user = newUser();

        assertThatThrownBy(() -> user.recordLoginFailure(NOW, 0, LOCK_FOR))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.recordLoginFailure(NOW, -1, LOCK_FOR))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.recordLoginFailure(NOW, 5, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.recordLoginFailure(NOW, 5, Duration.ofMinutes(-1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.recordLoginFailure(null, 5, LOCK_FOR)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> user.recordLoginFailure(NOW, 5, null)).isInstanceOf(NullPointerException.class);

        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
    }

    /** TC-19: disable và lock đổi status và chặn đăng nhập. */
    @Test
    void disableAndLockBlockLogin() {
        User user = newUser();

        user.disable();
        assertThat(user.getStatus()).isEqualTo(UserStatus.DISABLED);
        assertThat(user.canLogin(NOW)).isFalse();

        user.lock();
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.canLogin(NOW)).isFalse();
    }

    /** Ticket 0040 (ADR 0026 điểm 5, 6): khóa tay luôn không có lockedUntil, kể cả khi đang còn mốc khóa tạm cũ; không tự mở sau 15 phút. */
    @Test
    void manualLockClearsLockedUntilSoItNeverAutoUnlocks() {
        User user = newUser();
        user.recordFailedAttempt(NOW, 1, LOCK_FOR);
        assertThat(user.getLockedUntil()).isNotNull();

        user.lock();

        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.getLockedUntil()).isNull();
        assertThat(user.unlockIfExpired(NOW.plus(LOCK_FOR).plusSeconds(1))).isFalse();
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
    }

    /** Ticket 0040: changeUsername/changeEmail đặt giá trị mới (giữ nguyên hoa/thường), không đụng trường khác, và từ chối rỗng. */
    @Test
    void changeUsernameAndEmail() {
        User user = newUser();
        UserStatus status = user.getStatus();

        user.changeUsername("New_Name.01");
        user.changeEmail("New.Mail@Example.com");

        assertThat(user.getUsername()).isEqualTo("New_Name.01");
        assertThat(user.getEmail()).isEqualTo("New.Mail@Example.com");
        assertThat(user.getStatus()).isEqualTo(status);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> user.changeUsername("  "))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> user.changeEmail(""))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> user.changeUsername(null))
                .isInstanceOf(NullPointerException.class);
        assertThat(user.getUsername()).isEqualTo("New_Name.01");
    }

    /** TC-20: activate mở khóa: ACTIVE, xóa lockedUntil và bộ đếm. */
    @Test
    void activateUnlocksAndResetsCounters() {
        User user = newUser();
        user.recordLoginFailure(NOW, 1, LOCK_FOR);
        user.recordLoginFailure(NOW, 5, LOCK_FOR);
        user.lock();

        user.activate();

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getLockedUntil()).isNull();
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.canLogin(NOW)).isTrue();
    }

    /** TC-21: tài khoản đã xóa mềm không đăng nhập được dù status ACTIVE. */
    @Test
    void softDeletedUserCannotLogin() {
        User user = newUser();
        user.markDeleted(NOW);

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.canLogin(NOW.plusSeconds(1))).isFalse();
    }

    /** TC-22: changePassword đặt hash mới và mốc đổi. */
    @Test
    void changePasswordSetsHashAndTimestamp() {
        User user = newUser();

        user.changePassword("hashMoi", NOW);

        assertThat(user.getPasswordHash()).isEqualTo("hashMoi");
        assertThat(user.getPasswordChangedAt()).isEqualTo(NOW);
    }

    /** Ticket 0034 (CP-03): changePassword đặt lại bộ đếm sai về 0 nhưng không đổi trạng thái hay khóa tạm. */
    @Test
    void changePasswordResetsFailedAttemptsButKeepsLockAndStatus() {
        User user = newUser();
        user.recordLoginFailure(NOW, 2, LOCK_FOR);
        user.recordLoginFailure(NOW, 5, LOCK_FOR);
        assertThat(user.getFailedLoginAttempts()).isPositive();
        Instant lockedUntil = user.getLockedUntil();

        user.changePassword("hashMoi", NOW);

        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isEqualTo(lockedUntil);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    /** TC-23: hash rỗng, blank hoặc null bị từ chối và không đổi gì. */
    @Test
    void changePasswordRejectsBlankHash() {
        User user = newUser();

        assertThatThrownBy(() -> user.changePassword("", NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.changePassword("   ", NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.changePassword(null, NOW)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> user.changePassword("h", null)).isInstanceOf(NullPointerException.class);

        assertThat(user.getPasswordHash()).isEqualTo("x");
        assertThat(user.getPasswordChangedAt()).isNull();
    }

    /** TC-24: toString sau mọi thao tác không chứa hash, SĐT, họ tên; có username, email, status. */
    @Test
    void toStringNeverLeaksSensitiveFields() {
        User user = newUser();
        user.changePassword("SECRET-BCRYPT-HASH", NOW);
        user.updateProfile("Họ Tên Bí Mật", "0911111111", Gender.OTHER, LocalDate.of(2000, 1, 1));
        user.recordLoginFailure(NOW, 5, LOCK_FOR);
        user.lock();

        assertThat(user.toString()).contains("alice").contains("a@x.com").contains("LOCKED")
                .doesNotContain("SECRET-BCRYPT-HASH").doesNotContain("0911111111")
                .doesNotContain("Họ Tên Bí Mật").doesNotContain("passwordHash").doesNotContain("phone")
                .doesNotContain("fullName");
    }
}
