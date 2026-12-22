package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.UserRole;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy cập bảng {@code user_roles}; các truy vấn "hiện hành" chỉ xét mapping chưa thu hồi. */
public interface UserRoleRepository extends JpaRepository<UserRole, UUID> {

    /** Kiểm tra người dùng đang có vai trò này (mapping chưa thu hồi). */
    boolean existsByUserIdAndRoleIdAndDeletedAtIsNull(UUID userId, UUID roleId);

    /** Liệt kê các mapping vai trò đang hiệu lực của một người dùng. */
    List<UserRole> findByUserIdAndDeletedAtIsNull(UUID userId);
}
