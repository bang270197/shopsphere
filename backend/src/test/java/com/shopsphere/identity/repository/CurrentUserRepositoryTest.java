package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserRole;
import com.shopsphere.identity.domain.UserStatus;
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
 * Truy vấn phục vụ {@code GET /auth/me} (ticket 0033, việc 2) trên Postgres 16 thật: tìm user theo id <b>kể cả đã xóa
 * mềm</b> (khác các truy vấn JPQL bị {@code @SQLRestriction} lọc) và mã vai trò hiện hành sắp xếp theo mã. Mỗi test chạy
 * trong transaction được rollback. Ánh xạ ME-08, ME-11, ME-14..16.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class CurrentUserRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired UserRoleRepository userRoles;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    private User saveUser(String username) {
        return users.saveAndFlush(new User(username, username + "@example.com", "x", "Người Dùng", "0912345678"));
    }

    private UserRole assign(User user, SystemRole role) {
        UUID roleId = roles.findByCodeAndDeletedAtIsNull(role.getCode()).orElseThrow().getId();
        return userRoles.saveAndFlush(new UserRole(user.getId(), roleId, null));
    }

    /** ME-08: id không tồn tại → rỗng (service đổi thành 401). */
    @Test
    void unknownIdIsEmpty() {
        assertThat(users.findByIdIncludingDeleted(UUID.randomUUID())).isEmpty();
    }

    /** User còn sống được tìm thấy, deletedAt null, các trường hồ sơ đọc được. */
    @Test
    void findsLiveUser() {
        User saved = saveUser("live01");

        User found = users.findByIdIncludingDeleted(saved.getId()).orElseThrow();

        assertThat(found.getUsername()).isEqualTo("live01");
        assertThat(found.getEmail()).isEqualTo("live01@example.com");
        assertThat(found.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(found.getDeletedAt()).isNull();
        assertThat(found.getLastLoginAt()).isNull();
        assertThat(found.getCreatedAt()).isNotNull();
    }

    /** ME-11: user đã xóa mềm VẪN được tìm thấy (khác {@code findById}/JPQL), kèm {@code deletedAt}. */
    @Test
    void findsSoftDeletedUserUnlikeRestrictedQueries() {
        User saved = saveUser("gone01");
        jdbc.update("update identity.users set deleted_at = ? where id = ?", java.sql.Timestamp.from(Instant.now()),
                saved.getId());
        em.clear(); // bỏ bản sao đang nằm trong persistence context để truy vấn thật sự đọc DB

        assertThat(users.findByIdIncludingDeleted(saved.getId())).isPresent()
                .get().extracting(User::getDeletedAt).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from identity.users where id = ?", Integer.class, saved.getId()))
                .isEqualTo(1);
    }

    /** ME-16: nhiều vai trò sắp xếp theo mã. ME-15: không có vai trò → rỗng, không null. */
    @Test
    void rolesAreSortedByCodeAndEmptyWhenNone() {
        User both = saveUser("both01");
        assign(both, SystemRole.STAFF);
        assign(both, SystemRole.CUSTOMER);
        assign(both, SystemRole.ADMIN);
        User nobody = saveUser("nobody01");

        assertThat(roles.findEffectiveCodesByUserId(both.getId())).containsExactly("ADMIN", "CUSTOMER", "STAFF");
        assertThat(roles.findEffectiveCodesByUserId(nobody.getId())).isNotNull().isEmpty();
    }

    /** ME-14: mapping đã thu hồi và vai trò đã xóa mềm không xuất hiện. */
    @Test
    void revokedMappingAndDeletedRoleAreExcluded() {
        User user = saveUser("excl01");
        UserRole customer = assign(user, SystemRole.CUSTOMER);
        assign(user, SystemRole.STAFF);
        customer.markDeleted(Instant.now());
        userRoles.saveAndFlush(customer);
        assertThat(roles.findEffectiveCodesByUserId(user.getId())).containsExactly("STAFF");

        jdbc.update("update identity.roles set deleted_at = now() where code = 'STAFF'");
        assertThat(roles.findEffectiveCodesByUserId(user.getId())).isEmpty();
    }
}
