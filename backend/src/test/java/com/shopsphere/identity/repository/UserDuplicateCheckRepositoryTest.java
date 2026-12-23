package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.User;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Repository (Postgres thật) cho kiểm trùng khi đăng ký (ticket 0028): truy vấn native phải thấy cả tài khoản đã xóa
 * mềm và so sánh không phân biệt hoa/thường (TC-08..TC-10, TC-18..TC-20); và chứng minh truy vấn "không xóa" cũ không đủ.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class UserDuplicateCheckRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;

    /** Username đã tồn tại bị phát hiện bất kể hoa/thường; username lạ thì không. */
    @Test
    void usernameCheckIsCaseInsensitive() {
        users.saveAndFlush(new User("Customer01", "c1@x.com", "h", "An", "0912345678"));

        assertThat(users.existsUsernameIncludingDeleted("Customer01")).isTrue();
        assertThat(users.existsUsernameIncludingDeleted("customer01")).isTrue();
        assertThat(users.existsUsernameIncludingDeleted("CUSTOMER01")).isTrue();
        assertThat(users.existsUsernameIncludingDeleted("customer02")).isFalse();
    }

    /** Email đã tồn tại bị phát hiện bất kể hoa/thường. */
    @Test
    void emailCheckIsCaseInsensitive() {
        users.saveAndFlush(new User("u1234", "User@Example.com", "h", "An", "0912345678"));

        assertThat(users.existsEmailIncludingDeleted("user@example.com")).isTrue();
        assertThat(users.existsEmailIncludingDeleted("USER@EXAMPLE.COM")).isTrue();
        assertThat(users.existsEmailIncludingDeleted("other@example.com")).isFalse();
    }

    /** Tài khoản đã xóa mềm vẫn giữ username/email: truy vấn mới thấy, truy vấn "chưa xóa" cũ thì không (lý do viết native). */
    @Test
    void softDeletedAccountsStillBlockUsernameAndEmail() {
        User deleted = users.saveAndFlush(new User("Gone_User", "Gone@X.com", "h", "An", "0912345678"));
        deleted.markDeleted(Instant.parse("2026-12-22T10:00:00Z"));
        users.saveAndFlush(deleted);

        assertThat(users.existsUsernameIncludingDeleted("gone_user")).isTrue();
        assertThat(users.existsEmailIncludingDeleted("gone@x.com")).isTrue();
        assertThat(users.existsByUsernameIgnoreCaseAndDeletedAtIsNull("gone_user")).isFalse();
        assertThat(users.existsByEmailIgnoreCaseAndDeletedAtIsNull("gone@x.com")).isFalse();
    }

    /** Role CUSTOMER seed tìm được, gán được; sau khi xóa mềm thì không còn tìm thấy (service sẽ coi là lỗi cấu hình). */
    @Test
    void customerRoleIsFoundUntilSoftDeleted() {
        Role customer = roles.findByCodeAndDeletedAtIsNull("CUSTOMER").orElseThrow();
        assertThat(customer.isAssignable()).isTrue();

        customer.markDeleted(Instant.parse("2026-12-22T10:00:00Z"));
        roles.saveAndFlush(customer);
        assertThat(roles.findByCodeAndDeletedAtIsNull("CUSTOMER")).isEmpty();
    }
}
