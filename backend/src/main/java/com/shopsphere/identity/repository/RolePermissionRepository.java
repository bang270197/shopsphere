package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.RolePermission;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy cập bảng {@code role_permissions}; các truy vấn "hiện hành" chỉ xét mapping chưa thu hồi. */
public interface RolePermissionRepository extends JpaRepository<RolePermission, UUID> {

    /** Kiểm tra vai trò đang có quyền này (mapping chưa thu hồi). */
    boolean existsByRoleIdAndPermissionIdAndDeletedAtIsNull(UUID roleId, UUID permissionId);

    /** Liệt kê các mapping quyền đang hiệu lực của một vai trò. */
    List<RolePermission> findByRoleIdAndDeletedAtIsNull(UUID roleId);
}
