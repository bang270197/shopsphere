package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserRole;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.service.LastAdminGuard;
import java.time.Instant;
import java.util.UUID;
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
 * Repository (Postgres thật) cho các truy vấn của {@code PATCH /users/{id}} (ticket 0040, ADR 0026): kiểm trùng loại trừ
 * chính user (vẫn thấy tài khoản đã xóa mềm, không phân biệt hoa/thường) và đếm ADMIN ACTIVE đúng định nghĩa của design 4.4.
 * Ánh xạ UU-23..26, 36, 37, 39.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class UserUpdateRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired UserRoleRepository userRoles;

    private User user(String username) {
        return users.saveAndFlush(new User(username, username.toLowerCase() + "@x.com", "h", "An", "0912345678"));
    }

    private void grant(User user, String roleCode) {
        Role role = roles.findByCodeAndDeletedAtIsNull(roleCode).orElseThrow();
        userRoles.saveAndFlush(new UserRole(user.getId(), role.getId(), null));
    }

    /** UU-23, UU-26: username trùng người khác (mọi cách viết) thì true; trùng chính mình thì false; chưa dùng thì false. */
    @Test
    void usernameExcludingSelf() {
        User bob = user("Bob_01");
        User other = user("Other_02");

        assertThat(users.existsUsernameIncludingDeletedExcluding("bob_01", other.getId())).isTrue();
        assertThat(users.existsUsernameIncludingDeletedExcluding("BOB_01", other.getId())).isTrue();
        assertThat(users.existsUsernameIncludingDeletedExcluding("bob_01", bob.getId())).isFalse();
        assertThat(users.existsUsernameIncludingDeletedExcluding("free_name", other.getId())).isFalse();
    }

    /** UU-24: email tương tự, không phân biệt hoa/thường, loại trừ chính mình. */
    @Test
    void emailExcludingSelf() {
        User a = user("userA1");
        User b = user("userB1");

        assertThat(users.existsEmailIncludingDeletedExcluding("USERA1@X.COM", b.getId())).isTrue();
        assertThat(users.existsEmailIncludingDeletedExcluding("usera1@x.com", a.getId())).isFalse();
        assertThat(users.existsEmailIncludingDeletedExcluding("nobody@x.com", b.getId())).isFalse();
    }

    /** UU-25: tài khoản đã xóa mềm vẫn chặn username và email (chỉ mục V4 không có điều kiện xóa mềm). */
    @Test
    void softDeletedStillBlocks() {
        User gone = user("Gone_User");
        gone.markDeleted(Instant.parse("2026-12-22T10:00:00Z"));
        users.saveAndFlush(gone);
        User live = user("Live_User");

        assertThat(users.existsUsernameIncludingDeletedExcluding("gone_user", live.getId())).isTrue();
        assertThat(users.existsEmailIncludingDeletedExcluding("GONE_USER@x.com", live.getId())).isTrue();
    }

    /** UU-36, UU-37: chỉ đếm ADMIN ACTIVE chưa xóa mềm có liên kết ADMIN hiệu lực, loại trừ user chỉ định. */
    @Test
    void countsOnlyActiveAdminsExcludingTarget() {
        User target = user("admin_t");
        grant(target, "ADMIN");
        assertThat(users.countActiveAdminsExcluding(target.getId())).isZero();

        User other = user("admin_o");
        grant(other, "ADMIN");
        assertThat(users.countActiveAdminsExcluding(target.getId())).isEqualTo(1);
        assertThat(users.countActiveAdminsExcluding(UUID.randomUUID())).isEqualTo(2);
    }

    /** UU-36: ADMIN bị khóa, vô hiệu hóa, xóa mềm, bị gỡ vai trò, và người không phải ADMIN không được đếm. */
    @Test
    void doesNotCountLockedDisabledDeletedOrNonAdmins() {
        User target = user("admin_t");
        grant(target, "ADMIN");
        User locked = user("admin_l");
        grant(locked, "ADMIN");
        locked.lock();
        User disabled = user("admin_d");
        grant(disabled, "ADMIN");
        disabled.disable();
        User deleted = user("admin_x");
        grant(deleted, "ADMIN");
        deleted.markDeleted(Instant.parse("2026-12-22T10:00:00Z"));
        User revoked = user("admin_r");
        grant(revoked, "ADMIN");
        UserRole link = userRoles.findByUserIdAndDeletedAtIsNull(revoked.getId()).get(0);
        link.markDeleted(Instant.parse("2026-12-22T10:00:00Z"));
        User staff = user("staff_s");
        grant(staff, "STAFF");
        users.flush();
        userRoles.flush();

        assertThat(users.countActiveAdminsExcluding(target.getId())).isZero();
        assertThat(locked.getStatus()).isEqualTo(UserStatus.LOCKED);
    }

    /** Vai trò ADMIN đã xóa mềm thì không ai được tính là ADMIN. */
    @Test
    void deletedAdminRoleCountsNobody() {
        User target = user("admin_t");
        User other = user("admin_o");
        grant(other, "ADMIN");
        Role admin = roles.findByCodeAndDeletedAtIsNull("ADMIN").orElseThrow();
        admin.markDeleted(Instant.parse("2026-12-22T10:00:00Z"));
        roles.saveAndFlush(admin);

        assertThat(users.countActiveAdminsExcluding(target.getId())).isZero();
    }

    /** Khóa advisory theo transaction lấy được trong transaction và không ném lỗi (key cố định dùng chung). */
    @Test
    void advisoryLockCanBeAcquiredInTransaction() {
        assertThat(users.lockAdminInvariant(LastAdminGuard.LOCK_KEY)).isEqualTo(1);
    }
}
