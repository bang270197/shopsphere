package com.shopsphere.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit test thuần cho cờ quyền chỉ-ADMIN {@link PermissionCode#isAdminOnly()} và {@link Role#isSystemAdmin()} (TC-09, TC-10). */
class AdminGuardFlagsTest {

    /** TC-09: đúng ROLE_MANAGE và PERMISSION_MANAGE là chỉ-ADMIN, 12 mã còn lại thì không. */
    @Test
    void onlyRoleAndPermissionManageAreAdminOnly() {
        List<PermissionCode> adminOnly = Arrays.stream(PermissionCode.values())
                .filter(PermissionCode::isAdminOnly).toList();

        assertThat(adminOnly).containsExactlyInAnyOrder(PermissionCode.ROLE_MANAGE, PermissionCode.PERMISSION_MANAGE);
        assertThat(PermissionCode.values()).hasSize(14);
        assertThat(PermissionCode.PRODUCT_MANAGE.isAdminOnly()).isFalse();
        assertThat(PermissionCode.USER_UPDATE.isAdminOnly()).isFalse();
        assertThat(PermissionCode.USER_DELETE.isAdminOnly()).isFalse();
        assertThat(PermissionCode.ROLE_READ.isAdminOnly()).isFalse();
    }

    /** TC-10: chỉ role mã đúng {@code ADMIN} (phân biệt hoa/thường) là vai trò ADMIN hệ thống. */
    @Test
    void isSystemAdminOnlyForExactAdminCode() {
        assertThat(new Role("ADMIN", "Quản trị", null, true, true).isSystemAdmin()).isTrue();
        assertThat(new Role("STAFF", "Nhân viên", null, true, true).isSystemAdmin()).isFalse();
        assertThat(new Role("admin", "Quản trị", null, false, true).isSystemAdmin()).isFalse();
        assertThat(new Role("SUPPORT", "Hỗ trợ", null, false, true).isSystemAdmin()).isFalse();
    }
}
