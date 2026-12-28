package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shopsphere.common.config.AppProperties;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.repository.PermissionRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.identity.service.LoginOutcome.Kind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit test {@link LoginWriter} (ticket 0031, việc 3): bảng trạng thái của ADR 0019 điểm 2 và 14 dưới khóa dòng, bằng
 * mock và đồng hồ cố định (không {@code sleep}); tính nguyên tử và đồng thời thật nằm ở test tích hợp. Ánh xạ TC-13,
 * TC-16, TC-19..27, TC-36, TC-37.
 */
class LoginWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
    private static final Duration LOCK = Duration.ofMinutes(15);
    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit/5", "test-20261224100000000");

    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final PermissionRepository permissions = mock(PermissionRepository.class);
    private final SecurityEventRepository events = mock(SecurityEventRepository.class);
    private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
    private final AppProperties props = new AppProperties(null, null, new AppProperties.Security(4, 5, 15, 7, false), null);
    private final LoginWriter writer = new LoginWriter(users, roles, permissions, events, refreshTokens,
            Clock.fixed(NOW, ZoneOffset.UTC), props);

    private final UUID userId = UUID.randomUUID();
    private User user;

    /** Người dùng ACTIVE giả, trả về từ truy vấn khóa dòng; refresh token giả cho đường thành công. */
    @BeforeEach
    void setUp() {
        user = new User("alice", "alice@example.com", "hash", "Nguyễn Thị Alice", "0912345678");
        ReflectionTestUtils.setField(user, "id", userId);
        when(users.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(roles.findEffectiveCodesByUserId(userId)).thenReturn(List.of("CUSTOMER"));
        when(permissions.findEffectiveCodesByUserId(userId)).thenReturn(Set.of("product:read", "order:create"));
        when(refreshTokens.issue(any(), any())).thenReturn(
                new RefreshTokenService.IssuedRefreshToken("raw-token", NOW.plus(Duration.ofDays(7)), Duration.ofDays(7)));
    }

    /** Bắt các sự kiện đã lưu theo thứ tự ghi. */
    private List<SecurityEvent> savedEvents(int expected) {
        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events, times(expected)).save(captor.capture());
        return captor.getAllValues();
    }

    /** Loại sự kiện của các sự kiện đã lưu. */
    private List<SecurityEventType> types(List<SecurityEvent> saved) {
        return saved.stream().map(SecurityEvent::getEventType).toList();
    }

    /** Đặt người dùng vào trạng thái đã bị khóa 5 lần lúc {@code at}. */
    private void lockedAt(Instant at) {
        for (int i = 0; i < 5; i++) {
            user.recordFailedAttempt(at, 5, LOCK);
        }
    }

    /** TC-10, TC-25, TC-36: đúng mật khẩu → SUCCESS, đặt lại bộ đếm, ghi lastLogin, phát refresh token, một LOGIN_SUCCESS. */
    @Test
    void correctPasswordSucceedsAndResetsCounter() {
        user.recordFailedAttempt(NOW, 5, LOCK);
        user.recordFailedAttempt(NOW, 5, LOCK);

        LoginOutcome out = writer.apply(userId, true, CLIENT);

        assertThat(out.kind()).isEqualTo(Kind.SUCCESS);
        assertThat(out.user()).isSameAs(user);
        assertThat(out.roles()).containsExactly("CUSTOMER");
        assertThat(out.permissions()).containsExactly("order:create", "product:read");
        assertThat(out.refreshToken().rawToken()).isEqualTo("raw-token");
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLastLoginAt()).isEqualTo(NOW);
        SecurityEvent event = savedEvents(1).get(0);
        assertThat(event.getEventType()).isEqualTo(SecurityEventType.LOGIN_SUCCESS);
        assertThat(event.getResult()).isEqualTo(SecurityEventResult.SUCCESS);
        assertThat(event.getUserId()).isEqualTo(userId);
        assertThat(event.getIpAddress()).isEqualTo("203.0.113.9");
        assertThat(event.getUserAgent()).isEqualTo("JUnit/5");
        assertThat(event.getMetadata()).containsEntry("clientMessageId", "test-20261224100000000");
        verify(refreshTokens).issue(userId, CLIENT);
    }

    /** TC-13, TC-19, TC-37: sai mật khẩu → INVALID_CREDENTIALS, bộ đếm 1, vẫn ACTIVE, một LOGIN_FAILED, không refresh token. */
    @Test
    void wrongPasswordCountsAndRecordsOneFailure() {
        LoginOutcome out = writer.apply(userId, false, CLIENT);

        assertThat(out.kind()).isEqualTo(Kind.INVALID_CREDENTIALS);
        assertThat(user.getFailedLoginAttempts()).isEqualTo(1);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        SecurityEvent event = savedEvents(1).get(0);
        assertThat(event.getEventType()).isEqualTo(SecurityEventType.LOGIN_FAILED);
        assertThat(event.getResult()).isEqualTo(SecurityEventResult.FAILURE);
        assertThat(event.getMetadata()).containsEntry("reason", "BAD_PASSWORD")
                .containsEntry("clientMessageId", "test-20261224100000000");
        verifyNoInteractions(refreshTokens);
    }

    /** TC-19: các lần sai 1..4 đều 401 và chỉ LOGIN_FAILED; bộ đếm tăng đúng. */
    @Test
    void failuresOneToFourOnlyCount() {
        for (int i = 1; i <= 4; i++) {
            assertThat(writer.apply(userId, false, CLIENT).kind()).isEqualTo(Kind.INVALID_CREDENTIALS);
            assertThat(user.getFailedLoginAttempts()).isEqualTo(i);
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }
        assertThat(types(savedEvents(4))).containsOnly(SecurityEventType.LOGIN_FAILED);
    }

    /** TC-20: lần sai thứ 5 → INVALID_CREDENTIALS, LOCKED, now+15 phút, bộ đếm 5, ghi LOGIN_FAILED rồi ACCOUNT_LOCKED. */
    @Test
    void fifthFailureLocksAndRecordsBothEvents() {
        for (int i = 0; i < 4; i++) {
            user.recordFailedAttempt(NOW, 5, LOCK);
        }

        LoginOutcome out = writer.apply(userId, false, CLIENT);

        assertThat(out.kind()).isEqualTo(Kind.INVALID_CREDENTIALS);
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(LOCK));
        List<SecurityEvent> saved = savedEvents(2);
        assertThat(types(saved)).containsExactly(SecurityEventType.LOGIN_FAILED, SecurityEventType.ACCOUNT_LOCKED);
        assertThat(saved.get(1).getMetadata()).containsEntry("failedAttempts", 5).containsEntry("lockMinutes", 15);
    }

    /** TC-21: đang khóa còn hạn + đúng mật khẩu → ACCOUNT_LOCKED (423), không refresh token, bộ đếm không đổi, ghi LOGIN_FAILED lý do LOCKED. */
    @Test
    void lockedWithCorrectPasswordReports423WithoutChangingState() {
        lockedAt(NOW);
        Instant lockedUntil = user.getLockedUntil();

        LoginOutcome out = writer.apply(userId, true, CLIENT);

        assertThat(out.kind()).isEqualTo(Kind.ACCOUNT_LOCKED);
        assertThat(user.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(user.getLockedUntil()).isEqualTo(lockedUntil);
        SecurityEvent event = savedEvents(1).get(0);
        assertThat(event.getEventType()).isEqualTo(SecurityEventType.LOGIN_FAILED);
        assertThat(event.getMetadata()).containsEntry("reason", "LOCKED");
        verifyNoInteractions(refreshTokens);
    }

    /** TC-22 (ADR điểm 14): đang khóa + sai mật khẩu → 401, bộ đếm và hạn khóa không đổi (không kéo dài khóa), có LOGIN_FAILED. */
    @Test
    void lockedWithWrongPasswordIs401AndDoesNotExtendLock() {
        lockedAt(NOW.minusSeconds(60));
        Instant lockedUntil = user.getLockedUntil();

        LoginOutcome out = writer.apply(userId, false, CLIENT);

        assertThat(out.kind()).isEqualTo(Kind.INVALID_CREDENTIALS);
        assertThat(user.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(user.getLockedUntil()).isEqualTo(lockedUntil);
        assertThat(types(savedEvents(1))).containsExactly(SecurityEventType.LOGIN_FAILED);
    }

    /** TC-23: hết khóa + đúng mật khẩu → ACCOUNT_UNLOCKED rồi LOGIN_SUCCESS, bộ đếm 0, hạn khóa rỗng, SUCCESS. */
    @Test
    void expiredLockWithCorrectPasswordUnlocksThenSucceeds() {
        lockedAt(NOW.minus(LOCK).minusSeconds(1));

        LoginOutcome out = writer.apply(userId, true, CLIENT);

        assertThat(out.kind()).isEqualTo(Kind.SUCCESS);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
        assertThat(types(savedEvents(2))).containsExactly(SecurityEventType.ACCOUNT_UNLOCKED,
                SecurityEventType.LOGIN_SUCCESS);
    }

    /** TC-24: hết khóa + sai mật khẩu → ACCOUNT_UNLOCKED rồi LOGIN_FAILED, bộ đếm bắt đầu lại từ 1, vẫn ACTIVE. */
    @Test
    void expiredLockWithWrongPasswordUnlocksThenCountsFromOne() {
        lockedAt(NOW.minus(LOCK).minusSeconds(1));

        LoginOutcome out = writer.apply(userId, false, CLIENT);

        assertThat(out.kind()).isEqualTo(Kind.INVALID_CREDENTIALS);
        assertThat(user.getFailedLoginAttempts()).isEqualTo(1);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(types(savedEvents(2))).containsExactly(SecurityEventType.ACCOUNT_UNLOCKED,
                SecurityEventType.LOGIN_FAILED);
    }

    /** TC-26: đúng tại mốc {@code lockedUntil} coi là hết khóa; trước 1 mili-giây thì vẫn khóa. */
    @Test
    void boundaryExactlyAtLockedUntilIsExpired() {
        lockedAt(NOW.minus(LOCK)); // lockedUntil == NOW

        assertThat(writer.apply(userId, true, CLIENT).kind()).isEqualTo(Kind.SUCCESS);
    }

    /** Một mili-giây trước hạn vẫn còn khóa. */
    @Test
    void oneMillisecondBeforeDeadlineIsStillLocked() {
        lockedAt(NOW.minus(LOCK).plusMillis(1));

        assertThat(writer.apply(userId, true, CLIENT).kind()).isEqualTo(Kind.ACCOUNT_LOCKED);
    }

    /** TC-16, TC-27: DISABLED → 401 với mọi mật khẩu, lý do DISABLED, không mở khóa dù có hạn khóa đã qua, không token. */
    @Test
    void disabledIsAlways401AndNeverUnlocks() {
        lockedAt(NOW.minus(Duration.ofDays(1)));
        user.disable();

        assertThat(writer.apply(userId, true, CLIENT).kind()).isEqualTo(Kind.INVALID_CREDENTIALS);
        assertThat(writer.apply(userId, false, CLIENT).kind()).isEqualTo(Kind.INVALID_CREDENTIALS);

        assertThat(user.getStatus()).isEqualTo(UserStatus.DISABLED);
        List<SecurityEvent> saved = savedEvents(2);
        assertThat(saved).allSatisfy(e -> {
            assertThat(e.getEventType()).isEqualTo(SecurityEventType.LOGIN_FAILED);
            assertThat(e.getMetadata()).containsEntry("reason", "DISABLED");
        });
        verifyNoInteractions(refreshTokens);
    }

    /** Khóa tay của ADMIN (LOCKED không có hạn): không tự mở và không báo 423 "tạm thời" kể cả khi đúng mật khẩu. */
    @Test
    void manualAdminLockIs401EvenWithCorrectPassword() {
        user.lock();

        assertThat(writer.apply(userId, true, CLIENT).kind()).isEqualTo(Kind.INVALID_CREDENTIALS);
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        verifyNoInteractions(refreshTokens);
    }

    /** Tài khoản biến mất giữa lúc tra cứu và lúc khóa dòng (xóa mềm): 401, không ghi gì. */
    @Test
    void userDeletedBeforeLockIsInvalidCredentialsWithoutEvents() {
        when(users.findByIdForUpdate(userId)).thenReturn(Optional.empty());

        assertThat(writer.apply(userId, true, CLIENT).kind()).isEqualTo(Kind.INVALID_CREDENTIALS);
        verify(events, never()).save(any());
        verifyNoInteractions(refreshTokens);
    }

    /** TC-47: user-agent quá dài bị cắt 500, IP cắt 45; thiếu thì null; metadata không có mật khẩu/token. */
    @Test
    void truncatesClientDataAndKeepsMetadataClean() {
        writer.apply(userId, false, new ClientContext("9".repeat(80), "u".repeat(900), "t-20261224100000000"));
        SecurityEvent event = savedEvents(1).get(0);
        assertThat(event.getUserAgent()).hasSize(500);
        assertThat(event.getIpAddress()).hasSize(45);
        assertThat(event.getMetadata().keySet()).containsExactlyInAnyOrder("reason", "clientMessageId", "failedAttempts");
    }

    /** Không có clientMessageId (ngữ cảnh ngoài request) thì ghi {@code system}. */
    @Test
    void missingClientMessageIdFallsBackToSystem() {
        writer.apply(userId, false, new ClientContext(null, null));
        assertThat(savedEvents(1).get(0).getMetadata()).containsEntry("clientMessageId", "system");
    }
}
