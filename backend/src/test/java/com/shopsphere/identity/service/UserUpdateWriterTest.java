package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.UpdateUserRequest;
import com.shopsphere.identity.dto.UserUpdateResponse;
import com.shopsphere.identity.mapper.UserUpdateMapperImpl;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đơn vị cho {@link UserUpdateWriter} (ticket 0040, ADR 0026): thứ tự kiểm tra, no-op, chuyển trạng thái, thu hồi token, sự
 * kiện và dịch lỗi unique. Tính nguyên tử/đồng thời thật nằm ở test tích hợp. Ánh xạ UU-01..03, 08, 10, 23..32, 34..37, 39.
 */
class UserUpdateWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-28T09:30:00Z");
    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit/5", "admin-20261228093000000");

    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final SecurityEventRepository events = mock(SecurityEventRepository.class);
    private final LastAdminGuard guard = mock(LastAdminGuard.class);
    private final UserUpdateWriter writer = new UserUpdateWriter(users, roles, tokens, events, guard,
            new UserUpdateMapperImpl(), Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID actor = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private User target;

    @BeforeEach
    void setUp() {
        target = new User("Customer01", "customer01@example.com", "hash", "Nguyễn Văn A", "0912345678");
        ReflectionTestUtils.setField(target, "id", id);
        when(users.findByIdForUpdate(id)).thenReturn(Optional.of(target));
        when(users.saveAndFlush(any(User.class))).thenAnswer(i -> i.getArgument(0));
        when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of("CUSTOMER"));
        when(tokens.revokeActiveReturningFamilies(any(), any())).thenReturn(List.of());
    }

    private static UpdateUserRequest req(String username, String email, UserStatus status) {
        return new UpdateUserRequest(username, email, status);
    }

    private List<SecurityEvent> savedEvents() {
        ArgumentCaptor<SecurityEvent> c = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events, org.mockito.Mockito.atLeast(0)).save(c.capture());
        return c.getAllValues();
    }

    private static ApiException error(Runnable r) {
        return org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, r::run);
    }

    /** Phải chạy trong một transaction ghi (không readOnly): rollback toàn bộ khi một bước lỗi. */
    @Test
    void isTransactional() throws Exception {
        Transactional tx = UserUpdateWriter.class
                .getMethod("update", UUID.class, UUID.class, UpdateUserRequest.class, ClientContext.class)
                .getAnnotation(Transactional.class);

        assertThat(tx).isNotNull();
        assertThat(tx.readOnly()).isFalse();
    }

    /** UU-01: đổi email → lưu, ghi EMAIL_CHANGED với trước/sau, actor là người gọi, user là đích; không thu hồi token. */
    @Test
    void emailChangeWritesEventWithBeforeAfter() {
        UserUpdateResponse r = writer.update(actor, id, req(null, "new@example.com", null), CLIENT);

        assertThat(r.email()).isEqualTo("new@example.com");
        assertThat(r.username()).isEqualTo("Customer01");
        assertThat(r.revokedSessions()).isZero();
        List<SecurityEvent> saved = savedEvents();
        assertThat(saved).hasSize(1);
        SecurityEvent e = saved.get(0);
        assertThat(e.getEventType()).isEqualTo(SecurityEventType.EMAIL_CHANGED);
        assertThat(e.getResult()).isEqualTo(SecurityEventResult.SUCCESS);
        assertThat(e.getUserId()).isEqualTo(id);
        assertThat(e.getActorUserId()).isEqualTo(actor);
        assertThat(e.getIpAddress()).isEqualTo("203.0.113.9");
        assertThat(e.getMetadata()).containsEntry("before", "customer01@example.com")
                .containsEntry("after", "new@example.com").containsEntry("clientMessageId", "admin-20261228093000000");
        verify(tokens, never()).revokeActiveReturningFamilies(any(), any());
        verifyNoInteractions(guard);
    }

    /** UU-02, UU-26: đổi cách viết hoa/thường của chính username là thay đổi thật và vẫn hợp lệ (loại trừ chính mình). */
    @Test
    void caseOnlyUsernameChangeIsARealChange() {
        UserUpdateResponse r = writer.update(actor, id, req("customer01", null, null), CLIENT);

        assertThat(r.username()).isEqualTo("customer01");
        assertThat(savedEvents()).extracting(SecurityEvent::getEventType).containsExactly(SecurityEventType.USERNAME_CHANGED);
        verify(users).existsUsernameIncludingDeletedExcluding("customer01", id);
    }

    /** UU-03, UU-28: đổi cả ba trường → mỗi thay đổi một sự kiện theo thứ tự; trường không đổi không có sự kiện. */
    @Test
    void oneEventPerRealChange() {
        writer.update(actor, id, req("new_name", "customer01@example.com", UserStatus.DISABLED), CLIENT);

        assertThat(savedEvents()).extracting(SecurityEvent::getEventType)
                .containsExactly(SecurityEventType.USERNAME_CHANGED, SecurityEventType.ACCOUNT_DISABLED);
    }

    /** UU-27: mọi giá trị chuẩn hóa bằng hiện tại → không lưu, không sự kiện, không thu hồi, trả chi tiết hiện tại. */
    @Test
    void noOpWritesNothing() {
        UserUpdateResponse r = writer.update(actor, id,
                req("Customer01", "customer01@example.com", UserStatus.ACTIVE), CLIENT);

        assertThat(r.revokedSessions()).isZero();
        assertThat(r.username()).isEqualTo("Customer01");
        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(events, guard);
        verify(tokens, never()).revokeActiveReturningFamilies(any(), any());
        verify(users, never()).existsUsernameIncludingDeletedExcluding(anyString(), any());
    }

    /** UU-10, UU-11: không có bản ghi chưa xóa → 404 và không ghi gì. */
    @Test
    void missingTargetIs404() {
        when(users.findByIdForUpdate(id)).thenReturn(Optional.empty());

        ApiException e = error(() -> writer.update(actor, id, req(null, "a@b.com", null), CLIENT));

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);
        verify(users, never()).saveAndFlush(any());
    }

    /** UU-08: tự cập nhật (sub = id) bị chặn kể cả chỉ đổi email, sau 404 và trước kiểm trùng. */
    @Test
    void selfUpdateIsForbidden() {
        ApiException e = error(() -> writer.update(id, id, req(null, "a@b.com", null), CLIENT));

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SELF_UPDATE_NOT_ALLOWED);
        verify(users, never()).existsEmailIncludingDeletedExcluding(anyString(), any());
        verify(users, never()).saveAndFlush(any());
    }

    /** UU-23: username đã bị người khác dùng → 409 USERNAME_ALREADY_EXISTS và không lưu. */
    @Test
    void duplicateUsernameIs409() {
        when(users.existsUsernameIncludingDeletedExcluding("bob_01", id)).thenReturn(true);

        ApiException e = error(() -> writer.update(actor, id, req("bob_01", null, null), CLIENT));

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USERNAME_ALREADY_EXISTS);
        verify(users, never()).saveAndFlush(any());
    }

    /** UU-24: email trùng → 409 EMAIL_ALREADY_EXISTS; cả hai trùng thì username báo trước. */
    @Test
    void duplicateEmailIs409AndUsernameWinsWhenBothDuplicate() {
        when(users.existsEmailIncludingDeletedExcluding("a@x.com", id)).thenReturn(true);
        assertThat(error(() -> writer.update(actor, id, req(null, "a@x.com", null), CLIENT)).getErrorCode())
                .isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS);

        when(users.existsUsernameIncludingDeletedExcluding("bob_01", id)).thenReturn(true);
        assertThat(error(() -> writer.update(actor, id, req("bob_01", "a@x.com", null), CLIENT)).getErrorCode())
                .isEqualTo(ErrorCode.USERNAME_ALREADY_EXISTS);
    }

    /** UU-40: chốt cuối, vi phạm chỉ mục unique của DB khi lưu được dịch sang 409 theo tên chỉ mục. */
    @Test
    void uniqueIndexViolationAtFlushIs409() {
        when(users.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException("x",
                new ConstraintViolationException("dup", null, "ux_users_username_lower")));

        assertThat(error(() -> writer.update(actor, id, req("racer_01", null, null), CLIENT)).getErrorCode())
                .isEqualTo(ErrorCode.USERNAME_ALREADY_EXISTS);

        when(users.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException("x",
                new ConstraintViolationException("dup", null, "ux_users_email_lower")));
        assertThat(error(() -> writer.update(actor, id, req(null, "r@x.com", null), CLIENT)).getErrorCode())
                .isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS);
    }

    /** UU-29: ACTIVE → LOCKED: khóa tay không có locked_until, thu hồi token, ACCOUNT_LOCKED có source ADMIN_MANUAL và số phiên. */
    @Test
    void lockRevokesAndRecordsManualSource() {
        UUID f1 = UUID.randomUUID();
        UUID f2 = UUID.randomUUID();
        when(tokens.revokeActiveReturningFamilies(id, NOW)).thenReturn(List.of(f1, f1, f2));

        UserUpdateResponse r = writer.update(actor, id, req(null, null, UserStatus.LOCKED), CLIENT);

        assertThat(r.status()).isEqualTo(UserStatus.LOCKED);
        // Đếm token (hàng) chuyển trạng thái, không đếm family: 3 token thuộc 2 family -> 3 (ADR 0027 điểm 1).
        assertThat(r.revokedSessions()).isEqualTo(3);
        assertThat(target.getLockedUntil()).isNull();
        SecurityEvent e = savedEvents().get(0);
        assertThat(e.getEventType()).isEqualTo(SecurityEventType.ACCOUNT_LOCKED);
        assertThat(e.getMetadata()).containsEntry("source", "ADMIN_MANUAL").containsEntry("before", "ACTIVE")
                .containsEntry("after", "LOCKED").containsEntry("revokedSessions", 3);
        InOrder order = inOrder(users, tokens, events);
        order.verify(users).saveAndFlush(target);
        order.verify(tokens).revokeActiveReturningFamilies(id, NOW);
        order.verify(events).save(any(SecurityEvent.class));
    }

    /** UU-30, UU-34: → DISABLED thu hồi token và ghi ACCOUNT_DISABLED (cả từ LOCKED). */
    @Test
    void disableRevokesFromActiveOrLocked() {
        writer.update(actor, id, req(null, null, UserStatus.DISABLED), CLIENT);
        target.lock();
        writer.update(actor, id, req(null, null, UserStatus.DISABLED), CLIENT);

        assertThat(savedEvents()).extracting(SecurityEvent::getEventType)
                .containsExactly(SecurityEventType.ACCOUNT_DISABLED, SecurityEventType.ACCOUNT_DISABLED);
        verify(tokens, org.mockito.Mockito.times(2)).revokeActiveReturningFamilies(id, NOW);
    }

    /** UU-31, UU-32: → ACTIVE reset bộ đếm và locked_until, ghi ACCOUNT_ACTIVATED, không thu hồi token. */
    @Test
    void activateResetsLockoutAndDoesNotRevoke() {
        target.recordFailedAttempt(NOW, 1, Duration.ofMinutes(15));
        assertThat(target.getStatus()).isEqualTo(UserStatus.LOCKED);

        UserUpdateResponse r = writer.update(actor, id, req(null, null, UserStatus.ACTIVE), CLIENT);

        assertThat(r.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(target.getLockedUntil()).isNull();
        assertThat(target.getFailedLoginAttempts()).isZero();
        assertThat(r.revokedSessions()).isZero();
        assertThat(savedEvents()).extracting(SecurityEvent::getEventType).containsExactly(SecurityEventType.ACCOUNT_ACTIVATED);
        verify(tokens, never()).revokeActiveReturningFamilies(any(), any());
    }

    /** UU-35: DISABLED → LOCKED được phép, locked_until NULL (khóa tay). */
    @Test
    void disabledToLockedIsManualLock() {
        target.disable();

        writer.update(actor, id, req(null, null, UserStatus.LOCKED), CLIENT);

        assertThat(target.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(target.getLockedUntil()).isNull();
    }

    /** ADR 0026 điểm 6: user đang LOCKED do đăng nhập sai mà ADMIN đặt LOCKED lại là no-op (giữ locked_until, không sự kiện). */
    @Test
    void lockingAnAutoLockedUserIsNoOp() {
        target.recordFailedAttempt(NOW, 1, Duration.ofMinutes(15));
        Instant until = target.getLockedUntil();

        writer.update(actor, id, req(null, null, UserStatus.LOCKED), CLIENT);

        assertThat(target.getLockedUntil()).isEqualTo(until);
        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(events);
    }

    /** UU-36: đích là ADMIN ACTIVE bị khóa/vô hiệu hóa → phải qua guard; guard từ chối thì không lưu, không thu hồi, không sự kiện. */
    @Test
    void lastAdminGuardBlocksBeforeAnyWrite() {
        when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of("ADMIN"));
        doThrow(new ApiException(ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED)).when(guard).requireAnotherActiveAdmin(id);

        for (UserStatus s : new UserStatus[] {UserStatus.LOCKED, UserStatus.DISABLED}) {
            ApiException e = error(() -> writer.update(actor, id, req("new_name", null, s), CLIENT));
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
        }
        verify(users, never()).saveAndFlush(any());
        verify(tokens, never()).revokeActiveReturningFamilies(any(), any());
        verifyNoInteractions(events);
        assertThat(target.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    /** UU-37, UU-39, UU-51: guard chỉ chạy khi một ADMIN ACTIVE bị đưa ra khỏi ACTIVE; đổi email/username hay mở khóa thì không. */
    @Test
    void guardOnlyRunsWhenAnActiveAdminLeavesActive() {
        when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of("ADMIN"));
        writer.update(actor, id, req("admin_new", "admin@example.com", null), CLIENT);
        verifyNoInteractions(guard);

        writer.update(actor, id, req(null, null, UserStatus.LOCKED), CLIENT);
        verify(guard).requireAnotherActiveAdmin(id);

        // LOCKED → DISABLED: ADMIN đó đã không còn ACTIVE nên không làm giảm số ADMIN ACTIVE.
        org.mockito.Mockito.clearInvocations(guard);
        writer.update(actor, id, req(null, null, UserStatus.DISABLED), CLIENT);
        verifyNoInteractions(guard);
    }

    /** User không phải ADMIN bị khóa thì không cần guard. */
    @Test
    void nonAdminDoesNotNeedGuard() {
        writer.update(actor, id, req(null, null, UserStatus.LOCKED), CLIENT);

        verifyNoInteractions(guard);
    }

    /** UV-04, UV-05: số trả về bằng đúng số token vừa chuyển trạng thái trong request này (0 khi không còn token nào). */
    @Test
    void revokedSessionsEqualsRowsRevokedByThisRequest() {
        UUID sameFamily = UUID.randomUUID();
        when(tokens.revokeActiveReturningFamilies(id, NOW)).thenReturn(List.of(sameFamily, sameFamily), List.of());

        UserUpdateResponse first = writer.update(actor, id, req(null, null, UserStatus.DISABLED), CLIENT);
        UserUpdateResponse second = writer.update(actor, id, req(null, null, UserStatus.LOCKED), CLIENT);

        assertThat(first.revokedSessions()).isEqualTo(2);
        assertThat(second.revokedSessions()).isZero();
    }

    /** UV-01: response gọn đúng sáu thành phần (không roles/createdAt/lastLoginAt/passwordChangedAt). */
    @Test
    void responseHasExactlySixComponents() {
        assertThat(UserUpdateResponse.class.getRecordComponents()).extracting(c -> c.getName())
                .containsExactly("id", "username", "email", "status", "updatedAt", "revokedSessions");
    }
}
