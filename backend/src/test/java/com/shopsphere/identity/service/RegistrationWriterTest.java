package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserRole;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.RegisterRequest;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.identity.repository.UserRoleRepository;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit test {@link RegistrationWriter}: dữ liệu ba bản ghi ghi trong transaction, dịch lỗi unique theo tên chỉ mục, và
 * lỗi ở bước sau dừng các bước tiếp theo (rollback thật nằm ở test tích hợp) (TC-03..TC-05, TC-47..TC-50).
 */
class RegistrationWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-23T02:03:00Z");
    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit/5", "reg-001");

    private final UserRepository users = mock(UserRepository.class);
    private final UserRoleRepository userRoles = mock(UserRoleRepository.class);
    private final SecurityEventRepository events = mock(SecurityEventRepository.class);
    private final RegistrationWriter writer =
            new RegistrationWriter(users, userRoles, events, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID userId = UUID.randomUUID();
    private final Role role = role();
    private final RegisterRequest request = new RegisterRequest("Customer01", "Customer01@Example.com", "StrongPass123",
            "StrongPass123", "Nguyễn Văn A", "0912345678");

    private static Role role() {
        Role r = new Role("CUSTOMER", "Khách hàng", null, true, true);
        ReflectionTestUtils.setField(r, "id", UUID.randomUUID());
        return r;
    }

    @BeforeEach
    void stubSave() {
        when(users.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            ReflectionTestUtils.setField(u, "id", userId);
            return u;
        });
    }

    /** TC-03: user ACTIVE, giữ hoa/thường, đặt passwordChangedAt = lúc tạo theo Clock, lưu đúng bản băm. */
    @Test
    void createsActiveUserWithPasswordChangedAt() {
        User created = writer.register(request, "$2a$04$HASH", role, CLIENT);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(captor.capture());
        User u = captor.getValue();
        assertThat(created).isSameAs(u);
        assertThat(u.getUsername()).isEqualTo("Customer01");
        assertThat(u.getEmail()).isEqualTo("Customer01@Example.com");
        assertThat(u.getPasswordHash()).isEqualTo("$2a$04$HASH");
        assertThat(u.getFullName()).isEqualTo("Nguyễn Văn A");
        assertThat(u.getPhone()).isEqualTo("0912345678");
        assertThat(u.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(u.getPasswordChangedAt()).isEqualTo(NOW);
    }

    /** TC-04: gán đúng role CUSTOMER, assigned_by rỗng. */
    @Test
    void assignsCustomerRoleWithoutAssigner() {
        writer.register(request, "$2a$04$HASH", role, CLIENT);

        ArgumentCaptor<UserRole> captor = ArgumentCaptor.forClass(UserRole.class);
        verify(userRoles).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
        assertThat(captor.getValue().getRoleId()).isEqualTo(role.getId());
        assertThat(captor.getValue().getAssignedBy()).isNull();
    }

    /** TC-05: sự kiện USER_REGISTERED thành công, không actor, IP/user-agent, metadata {"role":"CUSTOMER","clientMessageId":...} (luôn có mã, Phase 2). */
    @Test
    void recordsUserRegisteredEventWithMinimalMetadata() {
        writer.register(request, "$2a$04$HASH", role, CLIENT);

        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events).save(captor.capture());
        SecurityEvent e = captor.getValue();
        assertThat(e.getEventType()).isEqualTo(SecurityEventType.USER_REGISTERED);
        assertThat(e.getResult()).isEqualTo(SecurityEventResult.SUCCESS);
        assertThat(e.getUserId()).isEqualTo(userId);
        assertThat(e.getActorUserId()).isNull();
        assertThat(e.getIpAddress()).isEqualTo("203.0.113.9");
        assertThat(e.getUserAgent()).isEqualTo("JUnit/5");
        assertThat(e.getMetadata()).isEqualTo(Map.of("role", "CUSTOMER", "clientMessageId", "reg-001"));
        assertThat(e.getDescription()).isNull();
    }

    /** TC-23 (0030): có clientMessageId hợp lệ thì metadata thêm khóa đó cạnh role, không có requestId. */
    @Test
    void metadataIncludesTheClientMessageIdWhenPresent() {
        writer.register(request, "$2a$04$HASH", role, new ClientContext("203.0.113.9", "JUnit/5", "reg-001"));

        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events).save(captor.capture());
        assertThat(captor.getValue().getMetadata())
                .isEqualTo(Map.of("role", "CUSTOMER", "clientMessageId", "reg-001"));
    }

    /** TC-23 (0030, Phase 2): ngữ cảnh không có clientMessageId (không đi qua bộ lọc) thì metadata vẫn có khóa, giá trị {@code system}. */
    @Test
    void metadataFallsBackToSystemWhenTheContextHasNoClientMessageId() {
        writer.register(request, "$2a$04$HASH", role, new ClientContext("203.0.113.9", "JUnit/5", null));

        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events).save(captor.capture());
        assertThat(captor.getValue().getMetadata()).isEqualTo(Map.of("role", "CUSTOMER", "clientMessageId", "system"));
    }

    /** TC-05: user-agent dài bị cắt còn 500 ký tự; thiếu IP/user-agent vẫn ghi được. */
    @Test
    void truncatesUserAgentAndToleratesMissingClientInfo() {
        writer.register(request, "$2a$04$HASH", role, new ClientContext(null, "x".repeat(900)));
        writer.register(request, "$2a$04$HASH", role, new ClientContext(null, null));

        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(events, org.mockito.Mockito.times(2)).save(captor.capture());
        assertThat(captor.getAllValues().get(0).getUserAgent()).hasSize(500);
        assertThat(captor.getAllValues().get(1).getUserAgent()).isNull();
        assertThat(captor.getAllValues().get(1).getIpAddress()).isNull();
    }

    private static DataIntegrityViolationException violation(String constraint) {
        return new DataIntegrityViolationException("could not execute statement",
                new ConstraintViolationException("duplicate key", new SQLException("dup", "23505"), constraint));
    }

    /** TC-49: vi phạm ux_users_username_lower (hai request đồng thời) → USERNAME_ALREADY_EXISTS; không gán role/ghi sự kiện. */
    @Test
    void translatesUsernameIndexViolation() {
        when(users.saveAndFlush(any(User.class))).thenThrow(violation("ux_users_username_lower"));
        assertThatThrownBy(() -> writer.register(request, "h", role, CLIENT)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USERNAME_ALREADY_EXISTS));
        verify(userRoles, never()).save(any());
        verify(events, never()).save(any());
    }

    /** TC-50: vi phạm ux_users_email_lower → EMAIL_ALREADY_EXISTS. */
    @Test
    void translatesEmailIndexViolation() {
        when(users.saveAndFlush(any(User.class))).thenThrow(violation("ux_users_email_lower"));
        assertThatThrownBy(() -> writer.register(request, "h", role, CLIENT)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS));
    }

    /** Tên chỉ mục khác hoặc lỗi không phải ràng buộc: không dịch, ném lại nguyên lỗi (thành 500 ở advice). */
    @Test
    void rethrowsUnknownIntegrityViolations() {
        DataIntegrityViolationException other = violation("ck_users_phone");
        when(users.saveAndFlush(any(User.class))).thenThrow(other);
        assertThatThrownBy(() -> writer.register(request, "h", role, CLIENT)).isSameAs(other);

        DataIntegrityViolationException bare = new DataIntegrityViolationException("boom");
        when(users.saveAndFlush(any(User.class))).thenThrow(bare);
        assertThatThrownBy(() -> writer.register(request, "h", role, CLIENT)).isSameAs(bare);
    }

    /** TC-47: gán role lỗi → lỗi lan ra (rollback), không ghi sự kiện. */
    @Test
    void roleAssignmentFailurePropagatesAndSkipsEvent() {
        doThrow(new IllegalStateException("role fail")).when(userRoles).save(any());
        assertThatThrownBy(() -> writer.register(request, "h", role, CLIENT)).isInstanceOf(IllegalStateException.class);
        verify(events, never()).save(any());
    }
}
