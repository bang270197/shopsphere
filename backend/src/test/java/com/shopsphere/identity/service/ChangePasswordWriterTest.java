package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.dto.ChangePasswordRequest;
import com.shopsphere.identity.dto.ChangePasswordResponse;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Đơn vị cho {@link ChangePasswordWriter} (ticket 0034): thứ tự kiểm tra, ghi và sự kiện. Ánh xạ CP-01..07, CP-16, CP-17, CP-26. */
class ChangePasswordWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-25T02:00:00Z");
    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit/5", "t-20261225020000000");

    private final UserRepository users = mock(UserRepository.class);
    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final SecurityEventRepository events = mock(SecurityEventRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final ChangePasswordWriter writer = new ChangePasswordWriter(users, tokens, events, encoder,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID userId = UUID.randomUUID();
    private final User user = new User("alice01", "a@example.com", encoder.encode("OldPassword1"), "Alice", "0912345678");

    private static ChangePasswordRequest req(String current, String next) {
        return new ChangePasswordRequest(current, next, next);
    }

    /** Thành công: băm mới khớp mật khẩu mới, mốc đổi, thu hồi đếm family khác nhau, ghi sự kiện đủ trường. */
    @Test
    void successUpdatesRevokesAndRecordsEvent() {
        when(users.findByIdIncludingDeletedForUpdate(userId)).thenReturn(Optional.of(user));
        UUID f1 = UUID.randomUUID();
        when(tokens.revokeActiveReturningFamilies(userId, NOW)).thenReturn(List.of(f1, f1, UUID.randomUUID()));

        ChangePasswordResponse r = writer.change(userId, req("OldPassword1", "NewPassword2"), CLIENT);

        assertThat(r.revokedSessions()).isEqualTo(2);
        assertThat(r.passwordChangedAt()).isEqualTo(NOW);
        assertThat(r.message()).isEqualTo(ChangePasswordResponse.MESSAGE);
        assertThat(encoder.matches("NewPassword2", user.getPasswordHash())).isTrue();
        assertThat(user.getPasswordChangedAt()).isEqualTo(NOW);
        verify(users).saveAndFlush(user);
        ArgumentCaptor<SecurityEvent> c = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events).save(c.capture());
        SecurityEvent e = c.getValue();
        assertThat(e.getEventType()).isEqualTo(SecurityEventType.PASSWORD_CHANGED);
        assertThat(e.getResult()).isEqualTo(SecurityEventResult.SUCCESS);
        assertThat(e.getUserId()).isEqualTo(userId);
        assertThat(e.getActorUserId()).isEqualTo(userId);
        assertThat(e.getIpAddress()).isEqualTo("203.0.113.9");
        assertThat(e.getUserAgent()).isEqualTo("JUnit/5");
        assertThat(e.getMetadata()).containsEntry("revokedSessions", 2).containsEntry("reason", "PASSWORD_CHANGED")
                .containsEntry("clientMessageId", "t-20261225020000000").hasSize(3);
        assertThat(e.toString() + e.getMetadata()).doesNotContain("OldPassword1").doesNotContain("NewPassword2")
                .doesNotContain(user.getPasswordHash());
    }

    /** CP-04: không có phiên nào vẫn đổi và ghi sự kiện với 0. */
    @Test
    void zeroSessionsStillChangesAndRecords() {
        when(users.findByIdIncludingDeletedForUpdate(userId)).thenReturn(Optional.of(user));
        when(tokens.revokeActiveReturningFamilies(userId, NOW)).thenReturn(List.of());

        assertThat(writer.change(userId, req("OldPassword1", "NewPassword2"), CLIENT).revokedSessions()).isZero();
        verify(events).save(any(SecurityEvent.class));
    }

    /** CP-16: không có bản ghi → INVALID_ACCESS_TOKEN, không ghi gì. */
    @Test
    void unknownUserIsInvalidAccessToken() {
        when(users.findByIdIncludingDeletedForUpdate(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> writer.change(userId, req("OldPassword1", "NewPassword2"), CLIENT))
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.INVALID_ACCESS_TOKEN);
        verify(events, never()).save(any());
        verify(tokens, never()).revokeActiveReturningFamilies(any(), any());
    }

    /** CP-17: LOCKED, DISABLED hoặc xóa mềm → ACCOUNT_NOT_ACTIVE, không đổi gì. */
    @Test
    void inactiveOrDeletedIsForbidden() {
        for (Runnable setup : new Runnable[] {user::lock, user::disable}) {
            setup.run();
            when(users.findByIdIncludingDeletedForUpdate(userId)).thenReturn(Optional.of(user));
            assertThatThrownBy(() -> writer.change(userId, req("OldPassword1", "NewPassword2"), CLIENT))
                    .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
        User deleted = mock(User.class);
        when(deleted.getDeletedAt()).thenReturn(NOW);
        when(users.findByIdIncludingDeletedForUpdate(userId)).thenReturn(Optional.of(deleted));
        assertThatThrownBy(() -> writer.change(userId, req("OldPassword1", "NewPassword2"), CLIENT))
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE);
        verify(events, never()).save(any());
    }

    /** CP-05: sai mật khẩu hiện tại → 401, không ghi, không thu hồi, bộ đếm không đổi. */
    @Test
    void wrongCurrentPasswordChangesNothing() {
        when(users.findByIdIncludingDeletedForUpdate(userId)).thenReturn(Optional.of(user));
        String hash = user.getPasswordHash();

        assertThatThrownBy(() -> writer.change(userId, req("WrongPassword", "NewPassword2"), CLIENT))
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.INVALID_CURRENT_PASSWORD);
        assertThat(user.getPasswordHash()).isEqualTo(hash);
        assertThat(user.getFailedLoginAttempts()).isZero();
        verify(users, never()).saveAndFlush(any());
        verify(tokens, never()).revokeActiveReturningFamilies(any(), any());
        verify(events, never()).save(any());
    }

    /** CP-07: mật khẩu mới trùng hiện tại → 400, không ghi. */
    @Test
    void sameAsCurrentIsRejected() {
        when(users.findByIdIncludingDeletedForUpdate(userId)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> writer.change(userId, req("OldPassword1", "OldPassword1"), CLIENT))
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.NEW_PASSWORD_SAME_AS_CURRENT);
        verify(users, never()).saveAndFlush(any());
        verify(events, never()).save(any());
    }

    /** Ngữ cảnh không có clientMessageId dùng "system"; IP/UA quá dài bị cắt. */
    @Test
    void defaultsAndTruncatesClientFields() {
        when(users.findByIdIncludingDeletedForUpdate(userId)).thenReturn(Optional.of(user));
        when(tokens.revokeActiveReturningFamilies(userId, NOW)).thenReturn(List.of());

        writer.change(userId, req("OldPassword1", "NewPassword2"), new ClientContext("1".repeat(100), "u".repeat(2000), null));

        ArgumentCaptor<SecurityEvent> c = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events).save(c.capture());
        assertThat(c.getValue().getMetadata()).containsEntry("clientMessageId", "system");
        assertThat(c.getValue().getIpAddress()).hasSize(ColumnText.MAX_IP_LENGTH);
        assertThat(c.getValue().getUserAgent()).hasSize(ColumnText.MAX_USER_AGENT_LENGTH);
    }
}
