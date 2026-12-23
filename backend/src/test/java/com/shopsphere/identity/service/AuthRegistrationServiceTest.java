package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.dto.ClientContext;
import com.shopsphere.identity.dto.RegisterRequest;
import com.shopsphere.identity.dto.RegisterResponse;
import com.shopsphere.identity.mapper.RegisterMapperImpl;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserRepository;
import com.shopsphere.support.LogCapture;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Unit test {@link AuthRegistrationService} (Mockito): thứ tự kiểm tra, vai trò CUSTOMER, băm ngoài transaction và việc
 * không lộ mật khẩu qua log (TC-08, TC-18, TC-27..TC-29, TC-33, TC-43, TC-46).
 */
class AuthRegistrationServiceTest {

    private static final ClientContext CLIENT = new ClientContext("203.0.113.9", "JUnit");

    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final RegistrationWriter writer = mock(RegistrationWriter.class);
    private final AuthRegistrationService service =
            new AuthRegistrationService(users, roles, encoder, writer, new RegisterMapperImpl());

    private LogCapture capture;

    @BeforeEach
    void attachLogAppender() {
        capture = new LogCapture();
    }

    @AfterEach
    void detachLogAppender() {
        capture.close();
    }

    private static RegisterRequest request(String password, String confirm) {
        return new RegisterRequest("customer01", "customer01@example.com", password, confirm, "Nguyễn Văn A",
                "0912345678");
    }

    private static Role customerRole(boolean assignable) {
        Role role = new Role("CUSTOMER", "Khách hàng", null, true, assignable);
        ReflectionTestUtils.setField(role, "id", UUID.randomUUID());
        return role;
    }

    /** TC-27/28: lệch mật khẩu bị chặn đầu tiên, không chạm DB, không băm, không ghi. */
    @Test
    void mismatchedPasswordsFailBeforeAnyLookup() {
        assertThatThrownBy(() -> service.register(request("StrongPass123", "StrongPass124"), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PASSWORD_MISMATCH));
        verifyNoInteractions(users, roles, encoder, writer);
    }

    /** TC-29: confirmPassword so khớp chính xác, khác nhau chỉ ở khoảng trắng vẫn là lệch. */
    @Test
    void confirmPasswordIsComparedExactlyWithoutTrimming() {
        assertThatThrownBy(() -> service.register(request(" Pass1234 ", "Pass1234"), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PASSWORD_MISMATCH));
    }

    /** TC-08: username trùng → 409 USERNAME_ALREADY_EXISTS; không băm, không ghi. */
    @Test
    void duplicateUsernameIsRejected() {
        when(users.existsUsernameIncludingDeleted("customer01")).thenReturn(true);
        assertThatThrownBy(() -> service.register(request("StrongPass123", "StrongPass123"), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USERNAME_ALREADY_EXISTS));
        verifyNoInteractions(encoder, writer);
    }

    /** TC-43: trùng cả hai thì trả USERNAME_ALREADY_EXISTS (username kiểm trước, email không cần kiểm). */
    @Test
    void bothDuplicatedReportsUsernameFirst() {
        when(users.existsUsernameIncludingDeleted(anyString())).thenReturn(true);
        when(users.existsEmailIncludingDeleted(anyString())).thenReturn(true);
        assertThatThrownBy(() -> service.register(request("StrongPass123", "StrongPass123"), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USERNAME_ALREADY_EXISTS));
        verify(users, never()).existsEmailIncludingDeleted(anyString());
    }

    /** TC-18: email trùng → 409 EMAIL_ALREADY_EXISTS. */
    @Test
    void duplicateEmailIsRejected() {
        when(users.existsEmailIncludingDeleted("customer01@example.com")).thenReturn(true);
        assertThatThrownBy(() -> service.register(request("StrongPass123", "StrongPass123"), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS));
        verifyNoInteractions(encoder, writer);
    }

    /** TC-46: role CUSTOMER thiếu/đã xóa mềm → 500, log lỗi cấu hình, không băm, không tạo user. */
    @Test
    void missingCustomerRoleIsAServerError() {
        when(roles.findByCodeAndDeletedAtIsNull("CUSTOMER")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.register(request("StrongPass123", "StrongPass123"), CLIENT))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);
                    assertThat(e.getMessage()).isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR.getMessage());
                });
        verifyNoInteractions(encoder, writer);
        assertThat(capture.from(AuthRegistrationService.class.getName()))
                .anySatisfy(ev -> assertThat(ev.level()).isEqualTo(Level.ERROR));
    }

    /** TC-46: role CUSTOMER không is_assignable → 500, không tạo user. */
    @Test
    void nonAssignableCustomerRoleIsAServerError() {
        when(roles.findByCodeAndDeletedAtIsNull("CUSTOMER")).thenReturn(Optional.of(customerRole(false)));
        assertThatThrownBy(() -> service.register(request("StrongPass123", "StrongPass123"), CLIENT))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR));
        verifyNoInteractions(encoder, writer);
        assertThat(capture.from(AuthRegistrationService.class.getName()))
                .anySatisfy(ev -> assertThat(ev.level()).isEqualTo(Level.ERROR));
    }

    /**
     * TC-01/TC-29/TC-33: thành công — băm đúng chuỗi mật khẩu (giữ khoảng trắng), băm NGOÀI transaction và SAU các kiểm
     * tra, gọi writer với bản băm, trả response đúng và log không chứa mật khẩu hay bản băm.
     */
    @Test
    void successHashesOutsideTransactionAfterChecksAndNeverLogsSecrets() {
        Role role = customerRole(true);
        RegisterRequest req = request(" S3cret Pass ", " S3cret Pass ");
        when(roles.findByCodeAndDeletedAtIsNull("CUSTOMER")).thenReturn(Optional.of(role));
        AtomicBoolean transactionActiveWhileHashing = new AtomicBoolean(true);
        when(encoder.encode(any())).thenAnswer(inv -> {
            transactionActiveWhileHashing.set(TransactionSynchronizationManager.isActualTransactionActive());
            return "$2a$04$HASHVALUE";
        });
        User saved = new User("customer01", "customer01@example.com", "$2a$04$HASHVALUE", "Nguyễn Văn A", "0912345678");
        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(saved, "id", id);
        ReflectionTestUtils.setField(saved, "createdAt", Instant.parse("2026-12-23T02:03:00Z"));
        when(writer.register(req, "$2a$04$HASHVALUE", role, CLIENT)).thenReturn(saved);

        RegisterResponse response = service.register(req, CLIENT);

        assertThat(transactionActiveWhileHashing).as("băm phải nằm ngoài transaction").isFalse();
        verify(encoder).encode(" S3cret Pass ");
        InOrder order = inOrder(users, roles, encoder, writer);
        order.verify(users).existsUsernameIncludingDeleted("customer01");
        order.verify(users).existsEmailIncludingDeleted("customer01@example.com");
        order.verify(roles).findByCodeAndDeletedAtIsNull("CUSTOMER");
        order.verify(encoder).encode(any());
        order.verify(writer).register(req, "$2a$04$HASHVALUE", role, CLIENT);
        assertThat(response).isEqualTo(new RegisterResponse(id, "customer01", "customer01@example.com", "Nguyễn Văn A",
                UserStatus.ACTIVE, List.of("CUSTOMER"), Instant.parse("2026-12-23T02:03:00Z")));
        assertThat(capture.from(AuthRegistrationService.class.getName())).isNotEmpty().allSatisfy(ev -> assertThat(ev.message())
                .doesNotContain("S3cret").doesNotContain("HASHVALUE").doesNotContain("0912345678"));
    }
}
