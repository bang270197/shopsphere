package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.UserRole;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng {@code user_roles}; các truy vấn "hiện hành" chỉ xét mapping chưa thu hồi. */
public interface UserRoleRepository extends JpaRepository<UserRole, UUID> {

    /** Kiểm tra người dùng đang có vai trò này (mapping chưa thu hồi). */
    boolean existsByUserIdAndRoleIdAndDeletedAtIsNull(UUID userId, UUID roleId);

    /** Liệt kê các mapping vai trò đang hiệu lực của một người dùng. */
    List<UserRole> findByUserIdAndDeletedAtIsNull(UUID userId);

    /**
     * Vai trò này còn người dùng nào đang giữ không (ticket 0046, ADR 0032 điểm 5, design 4.5): tồn tại {@code user_roles} chưa thu hồi
     * nối {@code users} chưa xóa mềm. <b>Không lọc theo trạng thái</b> người dùng (ACTIVE, LOCKED, DISABLED đều tính). Viết native
     * đúng như design để không phụ thuộc {@code @SQLRestriction}.
     */
    @Query(value = """
            select exists (
                select 1 from identity.user_roles ur
                join identity.users u on u.id = ur.user_id
                where ur.role_id = :roleId and ur.deleted_at is null and u.deleted_at is null)
            """, nativeQuery = true)
    boolean existsActiveHolder(@Param("roleId") UUID roleId);
}
