package com.shopsphere.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Unit test thuần cho {@link UserRole} và {@link RolePermission}: {@code assignedAt} chưa đặt trước khi lưu,
 * {@code isActive()} và {@code revoke(Instant)} (TC-28 phần trước khi lưu, TC-29).
 */
class AssignmentBehaviorTest {

    private static final Instant AT = Instant.parse("2026-12-22T10:00:00Z");

    /** TC-28: trước khi lưu assignedAt là null (không gán Instant.now() lúc new). */
    @Test
    void assignedAtIsNullBeforePersist() {
        assertThat(new UserRole(UUID.randomUUID(), UUID.randomUUID(), null).getAssignedAt()).isNull();
        assertThat(new RolePermission(UUID.randomUUID(), UUID.randomUUID()).getAssignedAt()).isNull();
    }

    /** TC-29: UserRole mới đang hiệu lực; revoke đặt deletedAt và hết hiệu lực. */
    @Test
    void userRoleRevoke() {
        UserRole userRole = new UserRole(UUID.randomUUID(), UUID.randomUUID(), null);
        assertThat(userRole.isActive()).isTrue();

        userRole.revoke(AT);

        assertThat(userRole.getDeletedAt()).isEqualTo(AT);
        assertThat(userRole.isActive()).isFalse();
    }

    /** TC-29: RolePermission cũng có isActive/revoke. */
    @Test
    void rolePermissionRevoke() {
        RolePermission rolePermission = new RolePermission(UUID.randomUUID(), UUID.randomUUID());
        assertThat(rolePermission.isActive()).isTrue();

        rolePermission.revoke(AT);

        assertThat(rolePermission.getDeletedAt()).isEqualTo(AT);
        assertThat(rolePermission.isActive()).isFalse();
    }
}
