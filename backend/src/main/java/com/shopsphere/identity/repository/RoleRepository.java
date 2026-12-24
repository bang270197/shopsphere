package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.Role;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng {@code roles}; chỉ trả vai trò chưa xóa mềm. */
public interface RoleRepository extends JpaRepository<Role, UUID> {

    /** Tìm vai trò chưa xóa theo mã (CUSTOMER, STAFF, ADMIN...). */
    Optional<Role> findByCodeAndDeletedAtIsNull(String code);

    /**
     * Mã các vai trò hiệu lực của người dùng, sắp xếp theo mã. Lọc {@code deleted_at IS NULL} tường minh ở người dùng,
     * mapping {@code user_roles} và vai trò (như {@code PermissionRepository.findEffectiveCodesByUserId}); không có vai
     * trò thì trả danh sách rỗng, không bao giờ null.
     */
    @Query("""
            select distinct r.code
            from User u, UserRole ur, Role r
            where u.id = :userId and u.deletedAt is null
              and ur.userId = u.id and ur.deletedAt is null
              and r.id = ur.roleId and r.deletedAt is null
            order by r.code
            """)
    List<String> findEffectiveCodesByUserId(@Param("userId") UUID userId);
}
