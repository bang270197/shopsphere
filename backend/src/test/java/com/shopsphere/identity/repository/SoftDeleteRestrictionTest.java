package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.Permission;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.RolePermission;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserRole;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Chứng minh {@code @SQLRestriction("deleted_at IS NULL")} trên 5 entity xóa mềm (ADR 0013, nguyên tắc 5): sau khi
 * {@code markDeleted} + flush + xóa persistence context, {@code findById}/{@code findAll}/{@code existsById}/{@code count}
 * và cả JPQL không lọc tường minh đều không thấy bản ghi đã xóa (TC-20); bản ghi vẫn còn trong DB (TC-22).
 * Chỗ cần nhìn bản ghi đã xóa dùng {@link JdbcTemplate} (native) có chủ đích.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class SoftDeleteRestrictionTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PermissionRepository permissions;
    @Autowired UserRoleRepository userRoles;
    @Autowired RolePermissionRepository rolePermissions;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;

    /** Mốc xóa cố định dùng trong test. */
    private static final Instant DELETED_AT = Instant.parse("2026-12-22T10:00:00Z");

    /**
     * Kiểm tra bộ bốn thao tác đọc mặc định của một repository: chỉ thấy bản ghi hiện hành, còn bản ghi đã xóa
     * (id {@code deletedId}) vẫn nằm trong DB (đếm native) nhưng không lọt ra qua JPA.
     */
    private <T> void assertHidden(JpaRepository<T, UUID> repo, String table, UUID deletedId, UUID currentId) {
        em.flush();
        em.clear();
        int nativeActive = jdbc.queryForObject("select count(*) from identity." + table + " where deleted_at is null", Integer.class);
        int nativeAll = jdbc.queryForObject("select count(*) from identity." + table, Integer.class);

        assertThat(nativeAll).as("bản ghi đã xóa vẫn còn trong DB (xóa mềm)").isGreaterThan(nativeActive);
        assertThat(repo.findById(deletedId)).as("findById").isEmpty();
        assertThat(repo.existsById(deletedId)).as("existsById").isFalse();
        assertThat(repo.findById(currentId)).as("bản ghi hiện hành vẫn thấy").isPresent();
        assertThat(repo.count()).as("count").isEqualTo(nativeActive);
        assertThat(repo.findAll()).as("findAll").hasSize(nativeActive);
    }

    /** TC-20: User đã xóa mềm không lọt ra qua findById/findAll/existsById/count, cả JPQL thuần. */
    @Test
    void hidesSoftDeletedUsers() {
        User current = users.saveAndFlush(new User("cur", "cur@x.com", "x", "A", "0912345678"));
        User deleted = users.saveAndFlush(new User("del", "del@x.com", "x", "A", "0912345678"));
        deleted.markDeleted(DELETED_AT);
        users.saveAndFlush(deleted);

        assertHidden(users, "users", deleted.getId(), current.getId());
        List<User> viaJpql = em.createQuery("select u from User u", User.class).getResultList();
        assertThat(viaJpql).extracting(User::getId).containsExactly(current.getId());
    }

    /** TC-20: Role đã xóa mềm bị ẩn (kể cả JPQL không lọc tường minh). */
    @Test
    void hidesSoftDeletedRoles() {
        Role current = roles.saveAndFlush(new Role("CUR", "Hiện hành", null, false, true));
        Role deleted = roles.saveAndFlush(new Role("DEL", "Đã xóa", null, false, true));
        deleted.markDeleted(DELETED_AT);
        roles.saveAndFlush(deleted);

        assertHidden(roles, "roles", deleted.getId(), current.getId());
        assertThat(em.createQuery("select r.code from Role r where r.code in ('CUR','DEL')", String.class)
                .getResultList()).containsExactly("CUR");
    }

    /** TC-20: Permission đã xóa mềm bị ẩn; dùng quyền seed {@code product:manage} làm bản ghi bị xóa. */
    @Test
    void hidesSoftDeletedPermissions() {
        Permission deleted = permissions.findByCodeAndDeletedAtIsNull("product:manage").orElseThrow();
        Permission current = permissions.findByCodeAndDeletedAtIsNull("product:read").orElseThrow();
        deleted.markDeleted(DELETED_AT);
        permissions.saveAndFlush(deleted);

        assertHidden(permissions, "permissions", deleted.getId(), current.getId());
        assertThat(em.createQuery("select p from Permission p", Permission.class).getResultList())
                .extracting(Permission::getCode).doesNotContain("product:manage").hasSize(11);
    }

    /** TC-20: UserRole đã thu hồi bị ẩn. */
    @Test
    void hidesSoftDeletedUserRoles() {
        User user = users.saveAndFlush(new User("ur", "ur@x.com", "x", "A", "0912345678"));
        UUID staff = roles.findByCodeAndDeletedAtIsNull("STAFF").orElseThrow().getId();
        UUID customer = roles.findByCodeAndDeletedAtIsNull("CUSTOMER").orElseThrow().getId();
        UserRole deleted = userRoles.saveAndFlush(new UserRole(user.getId(), staff, null));
        UserRole current = userRoles.saveAndFlush(new UserRole(user.getId(), customer, null));
        deleted.revoke(DELETED_AT);
        userRoles.saveAndFlush(deleted);

        assertHidden(userRoles, "user_roles", deleted.getId(), current.getId());
        assertThat(em.createQuery("select ur from UserRole ur where ur.userId = :u", UserRole.class)
                .setParameter("u", user.getId()).getResultList()).extracting(UserRole::getId)
                .containsExactly(current.getId());
    }

    /** TC-20: RolePermission đã thu hồi bị ẩn. */
    @Test
    void hidesSoftDeletedRolePermissions() {
        Role role = roles.saveAndFlush(new Role("RP", "RP", null, false, true));
        UUID read = permissions.findByCodeAndDeletedAtIsNull("product:read").orElseThrow().getId();
        UUID manage = permissions.findByCodeAndDeletedAtIsNull("product:manage").orElseThrow().getId();
        RolePermission deleted = rolePermissions.saveAndFlush(new RolePermission(role.getId(), manage));
        RolePermission current = rolePermissions.saveAndFlush(new RolePermission(role.getId(), read));
        deleted.revoke(DELETED_AT);
        rolePermissions.saveAndFlush(deleted);

        assertHidden(rolePermissions, "role_permissions", deleted.getId(), current.getId());
        assertThat(em.createQuery("select rp from RolePermission rp where rp.roleId = :r", RolePermission.class)
                .setParameter("r", role.getId()).getResultList()).extracting(RolePermission::getId)
                .containsExactly(current.getId());
    }

    /**
     * TC-22: thu hồi user_roles là xóa mềm, không xóa vật lý; đường xem lịch sử là truy vấn native có chủ đích
     * (JPA thường đã bị {@code @SQLRestriction} che bản ghi này).
     */
    @Test
    void revokedUserRoleStillExistsPhysicallyForNativeHistory() {
        User user = users.saveAndFlush(new User("hist", "hist@x.com", "x", "A", "0912345678"));
        UUID staff = roles.findByCodeAndDeletedAtIsNull("STAFF").orElseThrow().getId();
        UserRole mapping = userRoles.saveAndFlush(new UserRole(user.getId(), staff, null));
        mapping.revoke(DELETED_AT);
        userRoles.saveAndFlush(mapping);
        em.clear();

        // Native có chủ đích: xem lịch sử gán vai trò đã thu hồi (JPA không còn thấy).
        Integer physical = jdbc.queryForObject(
                "select count(*) from identity.user_roles where id = ? and deleted_at is not null",
                Integer.class, mapping.getId());
        assertThat(physical).isEqualTo(1);
        assertThat(userRoles.findById(mapping.getId())).isEmpty();
    }
}
