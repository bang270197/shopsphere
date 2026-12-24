package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserRole;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Truy vấn phục vụ đăng nhập (ticket 0031, việc 2) trên Postgres 16 thật: tìm theo identifier (username hoặc email,
 * không phân biệt hoa/thường, bỏ xóa mềm), tìm có khóa dòng, và mã vai trò hiệu lực. Mỗi test chạy trong transaction
 * được rollback. Ánh xạ TC-10..12, TC-15, TC-29.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class LoginRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    UserRepository users;

    @Autowired
    RoleRepository roles;

    @Autowired
    UserRoleRepository userRoles;

    @Autowired
    JdbcTemplate jdbc;

    /** Tạo và lưu một người dùng giả. */
    private User saveUser(String username, String email) {
        return users.saveAndFlush(new User(username, email, "x", "Người Dùng", "0912345678"));
    }

    /** Gán vai trò hệ thống cho người dùng. */
    private UserRole assign(User user, SystemRole role) {
        UUID roleId = roles.findByCodeAndDeletedAtIsNull(role.getCode()).orElseThrow().getId();
        return userRoles.saveAndFlush(new UserRole(user.getId(), roleId, null));
    }

    /** TC-10/11/12: tìm được bằng username hoặc email, mọi kiểu hoa/thường. */
    @Test
    void findsByUsernameOrEmailIgnoringCase() {
        User saved = saveUser("Customer01", "Customer01@Example.com");

        assertThat(users.findByIdentifier("customer01")).contains(saved);
        assertThat(users.findByIdentifier("CUSTOMER01")).contains(saved);
        assertThat(users.findByIdentifier("customer01@example.com")).contains(saved);
        assertThat(users.findByIdentifier("CUSTOMER01@EXAMPLE.COM")).contains(saved);
    }

    /** Không khớp thì rỗng; ký tự đại diện {@code %} và {@code _} không phải wildcard (so sánh bằng, không LIKE). */
    @Test
    void unknownIdentifierAndWildcardsFindNothing() {
        saveUser("customer01", "customer01@example.com");

        assertThat(users.findByIdentifier("nobody")).isEmpty();
        assertThat(users.findByIdentifier("%")).isEmpty();
        assertThat(users.findByIdentifier("customer0_")).isEmpty();
        assertThat(users.findByIdentifier("customer01 ")).isEmpty();
    }

    /** TC-15: tài khoản đã xóa mềm không tìm thấy, dù username/email vẫn bị giữ trong DB. */
    @Test
    void softDeletedUserIsNotFound() {
        User saved = saveUser("gone01", "gone01@example.com");
        saved.markDeleted(Instant.now());
        users.saveAndFlush(saved);

        assertThat(users.findByIdentifier("gone01")).isEmpty();
        assertThat(users.findByIdentifier("gone01@example.com")).isEmpty();
    }

    /** Tìm có khóa dòng theo id: thấy tài khoản còn sống, không thấy tài khoản đã xóa mềm. */
    @Test
    void findByIdForUpdateSeesOnlyLiveUsers() {
        User live = saveUser("live01", "live01@example.com");
        User dead = saveUser("dead01", "dead01@example.com");
        dead.markDeleted(Instant.now());
        users.saveAndFlush(dead);

        assertThat(users.findByIdForUpdate(live.getId())).contains(live);
        assertThat(users.findByIdForUpdate(dead.getId())).isEmpty();
        assertThat(users.findByIdForUpdate(UUID.randomUUID())).isEmpty();
    }

    /** TC-29: mã vai trò hiệu lực, sắp xếp ổn định; người không có vai trò nhận danh sách rỗng, không null. */
    @Test
    void effectiveRoleCodesAreSortedAndEmptyWhenNone() {
        User both = saveUser("both01", "both01@example.com");
        assign(both, SystemRole.STAFF);
        assign(both, SystemRole.CUSTOMER);
        User nobody = saveUser("nobody01", "nobody01@example.com");

        assertThat(roles.findEffectiveCodesByUserId(both.getId())).containsExactly("CUSTOMER", "STAFF");
        assertThat(roles.findEffectiveCodesByUserId(nobody.getId())).isNotNull().isEmpty();
    }

    /** TC-29: mapping đã thu hồi và vai trò đã xóa mềm không có mặt trong danh sách vai trò. */
    @Test
    void revokedMappingAndDeletedRoleAreExcluded() {
        User user = saveUser("excl01", "excl01@example.com");
        UserRole customer = assign(user, SystemRole.CUSTOMER);
        assign(user, SystemRole.STAFF);
        customer.markDeleted(Instant.now());
        userRoles.saveAndFlush(customer);
        assertThat(roles.findEffectiveCodesByUserId(user.getId())).containsExactly("STAFF");

        jdbc.update("update identity.roles set deleted_at = now() where code = 'STAFF'");
        assertThat(roles.findEffectiveCodesByUserId(user.getId())).isEmpty();
    }
}
