package com.shopsphere.architecture.fixture;

import com.shopsphere.identity.repository.RolePermissionRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserRoleRepository;
import java.util.UUID;

/** Lớp mẫu CỐ Ý vi phạm (chỉ có trong test): xóa cứng role, role_permissions, user_roles, dùng để chứng minh quy tắc ArchUnit bắt được. */
public class RoleHardDeleter {

    private final RoleRepository roles;
    private final RolePermissionRepository rolePermissions;
    private final UserRoleRepository userRoles;

    /** Nhận các repository cần dùng thử. */
    public RoleHardDeleter(RoleRepository roles, RolePermissionRepository rolePermissions, UserRoleRepository userRoles) {
        this.roles = roles;
        this.rolePermissions = rolePermissions;
        this.userRoles = userRoles;
    }

    /** Vi phạm: xóa cứng role theo id. */
    public void role(UUID id) {
        roles.deleteById(id);
    }

    /** Vi phạm: xóa cứng mọi mapping quyền. */
    public void permissions() {
        rolePermissions.deleteAll();
    }

    /** Vi phạm: xóa cứng mọi mapping người dùng-vai trò. */
    public void holders() {
        userRoles.deleteAll();
    }
}
