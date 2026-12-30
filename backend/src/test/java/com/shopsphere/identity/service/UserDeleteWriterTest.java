package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.UserDeleteResponse;
import com.shopsphere.identity.repository.RefreshTokenRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đơn vị cho {@link UserDeleteWriter} (ticket 0042, ADR 0028): thứ tự khóa dòng → 404 → tự xóa → ADMIN cuối → ghi → thu hồi
 * token → sự kiện, đúng một lần ghi sự kiện, không ghi gì khi bị từ chối. Tính nguyên tử và đồng thời thật ở test tích hợp.
 * Ánh xạ XD-01..11, 13, 26.
 */
class UserDeleteWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-29T02:30:00.123456789Z");
    private static final Instant NOW_MILLIS = Instant.parse("2026-12-29T02:30:00.123Z");
    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit/5", "admin-20261229023000000");

    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final SecurityEventRepository events = mock(SecurityEventRepository.class);
    private final LastAdminGuard guard = mock(LastAdminGuard.class);
    private final UserDeleteWriter writer = new UserDeleteWriter(users, roles, tokens, events, guard,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID actor = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private User target;

    @BeforeEach
    void setUp() {
        target = new User("Customer01", "customer01@example.com", "hash", "Nguyễn Văn A", "0912345678");
        ReflectionTestUtils.setField(target, "id", id);
        when(users.findByIdForUpdate(id)).thenReturn(Optional.of(target));
        when(users.softDelete(eq(id), any())).thenReturn(1);
        when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of("CUSTOMER"));
        when(tokens.revokeActiveReturningFamilies(any(), any())).thenReturn(List.of());
    }

    private static ApiException error(Runnable r) {
        return org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, r::run);
    }

    private SecurityEvent onlyEvent() {
        ArgumentCaptor<SecurityEvent> c = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events).save(c.capture());
        return c.getValue();
    }

    /** Phải chạy trong một transaction ghi (không readOnly): rollback toàn bộ khi một bước lỗi. */
    @Test
    void isTransactional() throws Exception {
        Transactional tx = UserDeleteWriter.class.getMethod("delete", UUID.class, UUID.class, ClientContext.class)
                .getAnnotation(Transactional.class);

        assertThat(tx).isNotNull();
        assertThat(tx.readOnly()).isFalse();
    }

    /** XD-01, XD-07, XD-09: xóa user thường → kết quả đúng bốn trường, thời điểm cắt về mili giây, không có token thì revokedSessions = 0. */
    @Test
    void deletesAndReturnsCompactResult() {
        UserDeleteResponse r = writer.delete(actor, id, CLIENT);

        assertThat(r.id()).isEqualTo(id);
        assertThat(r.deleted()).isTrue();
        assertThat(r.deletedAt()).isEqualTo(NOW_MILLIS);
        assertThat(r.revokedSessions()).isZero();
        verify(users).softDelete(id, NOW_MILLIS);
        verify(tokens).revokeActiveReturningFamilies(id, NOW_MILLIS);
        verify(guard, never()).requireAnotherActiveAdmin(any());
    }

    /** XD-08: revokedSessions = số token vừa bị thu hồi trong request. */
    @Test
    void countsRevokedTokens() {
        when(tokens.revokeActiveReturningFamilies(any(), any()))
                .thenReturn(List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()));

        assertThat(writer.delete(actor, id, CLIENT).revokedSessions()).isEqualTo(3);
    }

    /** XD-11, XD-35: đúng một sự kiện ACCOUNT_DELETED, actor là người gọi, user là đích, metadata đủ khóa, không email/username/token. */
    @Test
    void writesExactlyOneAccountDeletedEvent() {
        when(tokens.revokeActiveReturningFamilies(any(), any())).thenReturn(List.of(UUID.randomUUID(), UUID.randomUUID()));

        writer.delete(actor, id, CLIENT);

        SecurityEvent e = onlyEvent();
        assertThat(e.getEventType()).isEqualTo(SecurityEventType.ACCOUNT_DELETED);
        assertThat(e.getResult()).isEqualTo(SecurityEventResult.SUCCESS);
        assertThat(e.getUserId()).isEqualTo(id);
        assertThat(e.getActorUserId()).isEqualTo(actor);
        assertThat(e.getIpAddress()).isEqualTo("203.0.113.9");
        assertThat(e.getMetadata()).containsEntry("source", "ADMIN_MANUAL").containsEntry("oldStatus", "ACTIVE")
                .containsEntry("deletedAt", NOW_MILLIS.toString()).containsEntry("revokedSessions", 2)
                .containsEntry("clientMessageId", "admin-20261229023000000");
        assertThat(e.getMetadata().toString()).doesNotContain("customer01").doesNotContain("example.com")
                .doesNotContainIgnoringCase("token").doesNotContainIgnoringCase("password");
    }

    /** XD-02, XD-03: oldStatus phản ánh trạng thái trước khi xóa (LOCKED, DISABLED). */
    @Test
    void recordsOldStatus() {
        target.lock();
        writer.delete(actor, id, CLIENT);
        assertThat(onlyEvent().getMetadata()).containsEntry("oldStatus", "LOCKED");
    }

    /** XD-04, XD-20: không có dòng (không tồn tại hoặc đã xóa mềm, vì khóa dòng chỉ thấy user chưa xóa) → 404, không ghi gì. */
    @Test
    void missingTargetIs404AndWritesNothing() {
        when(users.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThat(error(() -> writer.delete(actor, id, CLIENT)).getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);

        verify(users, never()).softDelete(any(), any());
        verifyNoInteractions(tokens, events, guard);
    }

    /** XD-21: 404 đến trước tự xóa dưới khóa dòng. */
    @Test
    void notFoundBeatsSelfDelete() {
        when(users.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThat(error(() -> writer.delete(id, id, CLIENT)).getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);
    }

    /** XD-05: sub = id đích → 403 SELF_DELETE_NOT_ALLOWED, không ghi gì. */
    @Test
    void selfDeleteIsForbidden() {
        assertThat(error(() -> writer.delete(id, id, CLIENT)).getErrorCode()).isEqualTo(ErrorCode.SELF_DELETE_NOT_ALLOWED);

        verify(users, never()).softDelete(any(), any());
        verifyNoInteractions(tokens, events, guard);
    }

    /** XD-06: đích là ADMIN ACTIVE mà guard từ chối → 409, không đổi, không thu hồi token, không sự kiện. */
    @Test
    void lastActiveAdminIs409AndWritesNothing() {
        when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of("ADMIN"));
        doThrow(new ApiException(ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED)).when(guard).requireAnotherActiveAdmin(id);

        assertThat(error(() -> writer.delete(actor, id, CLIENT)).getErrorCode())
                .isEqualTo(ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);

        verify(users, never()).softDelete(any(), any());
        verifyNoInteractions(tokens, events);
    }

    /** Thứ tự khóa (mục 10F): khóa dòng đích trước, guard (khóa advisory) sau, ghi sau cùng; ADMIN ACTIVE còn người khác thì xóa được. */
    @Test
    void locksRowThenGuardThenWritesThenRevokesThenEvent() {
        when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of("ADMIN", "CUSTOMER"));

        writer.delete(actor, id, CLIENT);

        InOrder order = inOrder(users, guard, tokens, events);
        order.verify(users).findByIdForUpdate(id);
        order.verify(guard).requireAnotherActiveAdmin(id);
        order.verify(users).softDelete(id, NOW_MILLIS);
        order.verify(tokens).revokeActiveReturningFamilies(id, NOW_MILLIS);
        order.verify(events).save(any(SecurityEvent.class));
    }

    /** XD-26: ADMIN LOCKED/DISABLED không làm giảm số ADMIN ACTIVE nên không cần guard. */
    @Test
    void inactiveAdminSkipsGuard() {
        when(roles.findEffectiveCodesByUserId(id)).thenReturn(List.of("ADMIN"));
        target.lock();

        writer.delete(actor, id, CLIENT);

        verify(guard, never()).requireAnotherActiveAdmin(any());
        target.disable();
        writer.delete(actor, id, CLIENT);
        verify(guard, never()).requireAnotherActiveAdmin(any());
    }

    /** XD-14 (lớp bảo vệ cuối): UPDATE không đổi dòng nào (đã bị xóa giữa chừng) → 404, không thu hồi, không sự kiện. */
    @Test
    void zeroRowsUpdatedIs404() {
        when(users.softDelete(eq(id), any())).thenReturn(0);

        assertThat(error(() -> writer.delete(actor, id, CLIENT)).getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);

        verifyNoInteractions(tokens, events);
    }
}
