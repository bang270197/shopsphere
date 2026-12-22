package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.Permission;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng {@code permissions} và tính quyền hiệu lực của người dùng. */
public interface PermissionRepository extends JpaRepository<Permission, UUID> {

    /** Tìm quyền chưa xóa theo mã {@code resource:action}. */
    Optional<Permission> findByCodeAndDeletedAtIsNull(String code);

    /**
     * Trả hợp mã quyền hiệu lực của người dùng theo chuỗi users -> user_roles -> roles -> role_permissions -> permissions
     * (mục 10.6 của thiết kế). Lọc {@code deleted_at IS NULL} <b>ở cả 5 chỗ</b> (người dùng, hai bảng nối, vai trò, quyền)
     * và viết rõ trong câu truy vấn để không thể bỏ sót; không có quyền thì trả tập rỗng, không bao giờ null.
     */
    @Query("""
            select distinct p.code
            from User u, UserRole ur, Role r, RolePermission rp, Permission p
            where u.id = :userId and u.deletedAt is null
              and ur.userId = u.id and ur.deletedAt is null
              and r.id = ur.roleId and r.deletedAt is null
              and rp.roleId = r.id and rp.deletedAt is null
              and p.id = rp.permissionId and p.deletedAt is null
            """)
    Set<String> findEffectiveCodesByUserId(@Param("userId") UUID userId);
}
