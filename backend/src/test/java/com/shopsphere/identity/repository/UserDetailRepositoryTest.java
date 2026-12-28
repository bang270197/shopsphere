package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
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
 * Truy vấn chi tiết user (ticket 0039, ADR 0025) trên Postgres 16 thật: tìm theo id loại xóa mềm, đọc đủ các mốc thời
 * gian (kể cả null) và vai trò hiệu lực. Dữ liệu dựng bằng SQL để đặt được các mốc. Mỗi test chạy trong transaction được
 * rollback. Ánh xạ UD-01..03, 10..15, 20, 21.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class UserDetailRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final Instant T0 = Instant.parse("2026-12-20T08:30:00Z");

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired JdbcTemplate jdbc;

    private UUID insert(String username, String status, Instant updatedAt, Instant lastLogin, Instant pwdChanged,
            boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status, "
                + "created_at, updated_at, last_login_at, password_changed_at, deleted_at) "
                + "values (?, ?, ?, 'x', 'Người Dùng', '0912345678', ?, ?, ?, ?, ?, ?)", id, username,
                username + "@example.com", status, Timestamp.from(T0), Timestamp.from(updatedAt),
                lastLogin == null ? null : Timestamp.from(lastLogin),
                pwdChanged == null ? null : Timestamp.from(pwdChanged), deleted ? Timestamp.from(T0) : null);
        return id;
    }

    private void grant(UUID userId, SystemRole role, boolean revoked) {
        jdbc.update("insert into identity.user_roles (user_id, role_id, deleted_at) select ?, id, ? from identity.roles "
                + "where code = ? and deleted_at is null", userId, revoked ? Timestamp.from(T0) : null, role.getCode());
    }

    /** UD-01, UD-14, UD-15, UD-21: đọc đủ các mốc thời gian đúng giá trị DB; chưa đăng nhập/đổi mật khẩu thì null. */
    @Test
    void readsTimestampsIncludingNulls() {
        UUID full = insert("full", "ACTIVE", T0.plusSeconds(500), T0.plusSeconds(100), T0.plusSeconds(200), false);
        UUID fresh = insert("fresh", "ACTIVE", T0, null, null, false);

        User a = users.findByIdAndDeletedAtIsNull(full).orElseThrow();
        User b = users.findByIdAndDeletedAtIsNull(fresh).orElseThrow();

        assertThat(a.getCreatedAt()).isEqualTo(T0);
        assertThat(a.getUpdatedAt()).isEqualTo(T0.plusSeconds(500));
        assertThat(a.getLastLoginAt()).isEqualTo(T0.plusSeconds(100));
        assertThat(a.getPasswordChangedAt()).isEqualTo(T0.plusSeconds(200));
        assertThat(b.getLastLoginAt()).isNull();
        assertThat(b.getPasswordChangedAt()).isNull();
    }

    /** UD-02, UD-03: LOCKED và DISABLED vẫn được tìm thấy (không lọc theo trạng thái). */
    @Test
    void lockedAndDisabledAreFound() {
        UUID locked = insert("locked", "LOCKED", T0, null, null, false);
        UUID disabled = insert("disabled", "DISABLED", T0, null, null, false);

        assertThat(users.findByIdAndDeletedAtIsNull(locked).orElseThrow().getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(users.findByIdAndDeletedAtIsNull(disabled).orElseThrow().getStatus()).isEqualTo(UserStatus.DISABLED);
    }

    /** UD-10, UD-11: id không tồn tại hoặc đã xóa mềm → rỗng. */
    @Test
    void missingAndSoftDeletedAreEmpty() {
        UUID deleted = insert("gone", "ACTIVE", T0, null, null, true);

        assertThat(users.findByIdAndDeletedAtIsNull(deleted)).isEqualTo(Optional.empty());
        assertThat(users.findByIdAndDeletedAtIsNull(UUID.randomUUID())).isEmpty();
    }

    /** UD-12, UD-13, UD-20: vai trò hiệu lực sắp theo mã; liên kết bị thu hồi và vai trò xóa mềm không xuất hiện; không có thì rỗng. */
    @Test
    void effectiveRolesIgnoreRevokedAndDeleted() {
        UUID two = insert("two", "ACTIVE", T0, null, null, false);
        grant(two, SystemRole.STAFF, false);
        grant(two, SystemRole.CUSTOMER, false);
        grant(two, SystemRole.ADMIN, true);
        UUID none = insert("none", "ACTIVE", T0, null, null, false);
        UUID softRole = insert("softrole", "ACTIVE", T0, null, null, false);
        grant(softRole, SystemRole.ADMIN, false);
        jdbc.update("update identity.roles set deleted_at = now() where code = 'ADMIN'");

        assertThat(roles.findEffectiveCodesByUserId(two)).containsExactly("CUSTOMER", "STAFF");
        assertThat(roles.findEffectiveCodesByUserId(none)).isEmpty();
        assertThat(roles.findEffectiveCodesByUserId(softRole)).isEmpty();
    }
}
