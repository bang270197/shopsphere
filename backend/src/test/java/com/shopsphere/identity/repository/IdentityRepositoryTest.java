package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.identity.domain.PermissionCode;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.RolePermission;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserRole;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm tra các repository của module identity trên Postgres thật (Flyway V2). Mỗi test chạy trong một
 * transaction và được rollback, nên dữ liệu seed vai trò/quyền luôn nguyên vẹn.
 * <p>
 * Ánh xạ test case: TC-18..TC-25 (quyền hiệu lực, tìm user chưa xóa, phân trang sự kiện).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class IdentityRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    UserRepository users;

    @Autowired
    RoleRepository roles;

    @Autowired
    PermissionRepository permissions;

    @Autowired
    UserRoleRepository userRoles;

    @Autowired
    RolePermissionRepository rolePermissions;

    @Autowired
    SecurityEventRepository events;

    @Autowired
    JdbcTemplate jdbc;

    /** Tạo và lưu một người dùng giả. */
    private User saveUser(String username, String email) {
        return users.saveAndFlush(new User(username, email, "x", "Người Dùng", "0912345678"));
    }

    /** Gán vai trò hệ thống cho người dùng và trả về dòng user_roles. */
    private UserRole assign(User user, SystemRole role) {
        UUID roleId = roles.findByCodeAndDeletedAtIsNull(role.getCode()).orElseThrow().getId();
        return userRoles.saveAndFlush(new UserRole(user.getId(), roleId, null));
    }

    /** Mã quyền hiệu lực của người dùng dưới dạng chuỗi. */
    private Set<String> effective(User user) {
        return permissions.findEffectiveCodesByUserId(user.getId());
    }

    /** Toàn bộ mã của enum PermissionCode dưới dạng tập chuỗi. */
    private Set<String> allCodes() {
        return Arrays.stream(PermissionCode.values()).map(PermissionCode::getCode).collect(Collectors.toSet());
    }

    /** TC-18 (0043): ADMIN có đủ 14 mã quyền. */
    @Test
    void adminHasAllFourteenPermissions() {
        User admin = saveUser("admin", "admin@x.com");
        assign(admin, SystemRole.ADMIN);

        assertThat(effective(admin)).hasSize(14).isEqualTo(allCodes());
    }

    /** TC-19: CUSTOMER có 3 mã; người không có vai trò nào nhận tập rỗng, không null. */
    @Test
    void customerHasThreePermissionsAndUserWithoutRolesHasEmptySet() {
        User customer = saveUser("cus", "c@x.com");
        assign(customer, SystemRole.CUSTOMER);
        User nobody = saveUser("nobody", "n@x.com");

        assertThat(effective(customer)).containsExactlyInAnyOrder("product:read", "order:create", "order:read_own");
        assertThat(effective(nobody)).isNotNull().isEmpty();
    }

    /** TC-20: có CUSTOMER và STAFF thì nhận hợp 5 mã, product:read không trùng. */
    @Test
    void unionsPermissionsOfSeveralRoles() {
        User both = saveUser("both", "both@x.com");
        assign(both, SystemRole.CUSTOMER);
        assign(both, SystemRole.STAFF);

        assertThat(effective(both)).containsExactlyInAnyOrder(
                "product:read", "order:create", "order:read_own", "order:read", "order:update");
    }

    /** TC-21: mapping user_roles đã thu hồi thì không tính quyền của vai trò đó. */
    @Test
    void revokedUserRoleContributesNoPermissions() {
        User staff = saveUser("staff", "s@x.com");
        UserRole mapping = assign(staff, SystemRole.STAFF);
        assertThat(effective(staff)).hasSize(3);

        mapping.markDeleted(Instant.now());
        userRoles.saveAndFlush(mapping);

        assertThat(effective(staff)).isEmpty();
    }

    /** TC-22a: vai trò đã xóa mềm thì quyền của nó biến mất. */
    @Test
    void softDeletedRoleContributesNoPermissions() {
        User staff = saveUser("staff", "s@x.com");
        assign(staff, SystemRole.STAFF);

        jdbc.update("update identity.roles set deleted_at = now() where code = 'STAFF'");

        assertThat(effective(staff)).isEmpty();
    }

    /** TC-22b: quyền đã xóa mềm không còn trong tập hiệu lực, các quyền khác giữ nguyên. */
    @Test
    void softDeletedPermissionIsExcluded() {
        User staff = saveUser("staff", "s@x.com");
        assign(staff, SystemRole.STAFF);

        jdbc.update("update identity.permissions set deleted_at = now() where code = 'order:update'");

        assertThat(effective(staff)).containsExactlyInAnyOrder("product:read", "order:read");
    }

    /** TC-22c: mapping role_permissions đã thu hồi thì quyền đó không được tính. */
    @Test
    void revokedRolePermissionIsExcluded() {
        User staff = saveUser("staff", "s@x.com");
        assign(staff, SystemRole.STAFF);

        jdbc.update("update identity.role_permissions set deleted_at = now() where id = ("
                + "select rp.id from identity.role_permissions rp "
                + "join identity.roles r on r.id = rp.role_id join identity.permissions p on p.id = rp.permission_id "
                + "where r.code = 'STAFF' and p.code = 'order:update')");

        assertThat(effective(staff)).containsExactlyInAnyOrder("product:read", "order:read");
    }

    /** TC-23: người dùng đã xóa mềm thì không có quyền nào. */
    @Test
    void softDeletedUserHasNoPermissions() {
        User admin = saveUser("admin", "admin@x.com");
        assign(admin, SystemRole.ADMIN);

        admin.markDeleted(Instant.now());
        users.saveAndFlush(admin);

        assertThat(effective(admin)).isNotNull().isEmpty();
    }

    /** TC-24: tìm theo email/username không phân biệt hoa/thường và chỉ thấy bản ghi chưa xóa. */
    @Test
    void findsOnlyActiveUsersIgnoringCase() {
        User deleted = saveUser("old", "old@x.com");
        deleted.markDeleted(Instant.now());
        users.saveAndFlush(deleted);
        User active = saveUser("Alice", "A@x.com");

        assertThat(users.findByEmailIgnoreCaseAndDeletedAtIsNull("a@X.COM")).get()
                .extracting(User::getId).isEqualTo(active.getId());
        assertThat(users.findByUsernameIgnoreCaseAndDeletedAtIsNull("ALICE")).get()
                .extracting(User::getId).isEqualTo(active.getId());
        assertThat(users.findByUsernameIgnoreCaseAndDeletedAtIsNull("old")).isEmpty();
        assertThat(users.existsByEmailIgnoreCaseAndDeletedAtIsNull("a@x.com")).isTrue();
        assertThat(users.existsByEmailIgnoreCaseAndDeletedAtIsNull("none@x.com")).isFalse();
        assertThat(users.existsByUsernameIgnoreCaseAndDeletedAtIsNull("alice")).isTrue();
        // ADR 0015: tài khoản đã xóa mềm vẫn giữ username/email, truy vấn "chưa xóa" không thấy nhưng DB vẫn chặn tái dùng.
        assertThat(users.existsByEmailIgnoreCaseAndDeletedAtIsNull("old@x.com")).isFalse();
        assertThatThrownBy(() -> saveUser("OLD", "other@x.com")).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** Tra vai trò theo mã chỉ trả vai trò chưa xóa; mapping hiệu lực của user-role và role-permission. */
    @Test
    void lookupsIgnoreSoftDeletedRows() {
        assertThat(roles.findByCodeAndDeletedAtIsNull("STAFF")).isPresent();
        assertThat(permissions.findByCodeAndDeletedAtIsNull(PermissionCode.ORDER_UPDATE.getCode())).isPresent();

        User staff = saveUser("staff", "s@x.com");
        UserRole mapping = assign(staff, SystemRole.STAFF);
        UUID roleId = mapping.getRoleId();
        assertThat(userRoles.existsByUserIdAndRoleIdAndDeletedAtIsNull(staff.getId(), roleId)).isTrue();
        assertThat(userRoles.findByUserIdAndDeletedAtIsNull(staff.getId())).hasSize(1);
        UUID permissionId = permissions.findByCodeAndDeletedAtIsNull("order:update").orElseThrow().getId();
        assertThat(rolePermissions.existsByRoleIdAndPermissionIdAndDeletedAtIsNull(roleId, permissionId)).isTrue();
        assertThat(rolePermissions.findByRoleIdAndDeletedAtIsNull(roleId)).hasSize(3);

        mapping.markDeleted(Instant.now());
        userRoles.saveAndFlush(mapping);
        assertThat(userRoles.existsByUserIdAndRoleIdAndDeletedAtIsNull(staff.getId(), roleId)).isFalse();

        jdbc.update("update identity.roles set deleted_at = now() where code = 'STAFF'");
        assertThat(roles.findByCodeAndDeletedAtIsNull("STAFF")).isEmpty();
    }

    /** TC-25: sự kiện bảo mật trả mới nhất trước và phân trang đúng. */
    @Test
    void listsSecurityEventsNewestFirstWithPaging() {
        User user = saveUser("e", "e@x.com");
        Instant base = Instant.parse("2026-12-22T00:00:00Z");
        for (int i = 0; i < 3; i++) {
            events.saveAndFlush(SecurityEvent.builder().userId(user.getId())
                    .eventType(SecurityEventType.LOGIN_SUCCESS).result(SecurityEventResult.SUCCESS)
                    .createdAt(base.plus(i, ChronoUnit.MINUTES)).build());
        }

        Page<SecurityEvent> first = events.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, 2));
        Page<SecurityEvent> second = events.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(1, 2));

        assertThat(first.getTotalElements()).isEqualTo(3);
        List<Instant> firstTimes = first.getContent().stream().map(SecurityEvent::getCreatedAt).toList();
        assertThat(firstTimes).containsExactly(base.plus(2, ChronoUnit.MINUTES), base.plus(1, ChronoUnit.MINUTES));
        assertThat(second.getContent()).hasSize(1);
        assertThat(second.getContent().get(0).getCreatedAt()).isEqualTo(base);
    }

    /** TC-27 (0025): lưu một Role mới (không phải hệ thống) rồi tìm lại bằng mã. */
    @Test
    void savesNewRoleAndFindsItByCode() {
        Role saved = roles.saveAndFlush(new Role("SUPPORT", "Hỗ trợ", "Mô tả", false, true));

        Role found = roles.findByCodeAndDeletedAtIsNull("SUPPORT").orElseThrow();
        assertThat(found.getId()).isEqualTo(saved.getId());
        assertThat(found.getName()).isEqualTo("Hỗ trợ");
        assertThat(found.isSystem()).isFalse();
        assertThat(found.isAssignable()).isTrue();
        assertThat(found.getCreatedAt()).isNotNull();
    }

    /** TC-28 (0025): assignedAt do @PrePersist đặt; không đổi khi cập nhật lại (thu hồi). */
    @Test
    void assignedAtIsSetOnPersistAndStaysOnUpdate() {
        User user = saveUser("assign", "assign@x.com");
        UserRole userRole = new UserRole(user.getId(), roles.findByCodeAndDeletedAtIsNull("STAFF").orElseThrow().getId(), null);
        RolePermission rolePermission = new RolePermission(
                roles.saveAndFlush(new Role("TMP", "Tạm", null, false, true)).getId(),
                permissions.findByCodeAndDeletedAtIsNull("product:read").orElseThrow().getId());
        assertThat(userRole.getAssignedAt()).isNull();
        assertThat(rolePermission.getAssignedAt()).isNull();

        userRoles.saveAndFlush(userRole);
        rolePermissions.saveAndFlush(rolePermission);
        Instant firstUserRole = userRole.getAssignedAt();
        Instant firstRolePermission = rolePermission.getAssignedAt();
        assertThat(firstUserRole).isNotNull();
        assertThat(firstRolePermission).isNotNull();

        userRole.revoke(Instant.parse("2030-01-01T00:00:00Z"));
        rolePermission.revoke(Instant.parse("2030-01-01T00:00:00Z"));
        userRoles.saveAndFlush(userRole);
        rolePermissions.saveAndFlush(rolePermission);

        assertThat(jdbc.queryForObject("select assigned_at from identity.user_roles where id = ?",
                java.sql.Timestamp.class, userRole.getId()).toInstant()).isEqualTo(firstUserRole.truncatedTo(ChronoUnit.MICROS));
        assertThat(userRole.getAssignedAt()).isEqualTo(firstUserRole);
        assertThat(rolePermission.getAssignedAt()).isEqualTo(firstRolePermission);
        assertThat(userRoles.existsByUserIdAndRoleIdAndDeletedAtIsNull(user.getId(), userRole.getRoleId())).isFalse();
    }
}
