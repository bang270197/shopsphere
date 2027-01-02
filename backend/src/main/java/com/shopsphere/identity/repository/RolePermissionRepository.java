package com.shopsphere.identity.repository;

import com.shopsphere.identity.domain.RolePermission;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng {@code role_permissions}; các truy vấn "hiện hành" chỉ xét mapping chưa thu hồi. */
public interface RolePermissionRepository extends JpaRepository<RolePermission, UUID> {

    /** Kiểm tra vai trò đang có quyền này (mapping chưa thu hồi). */
    boolean existsByRoleIdAndPermissionIdAndDeletedAtIsNull(UUID roleId, UUID permissionId);

    /** Liệt kê các mapping quyền đang hiệu lực của một vai trò. */
    List<RolePermission> findByRoleIdAndDeletedAtIsNull(UUID roleId);

    /**
     * Xóa mềm hàng loạt mọi mapping quyền <b>đang hiệu lực</b> của một vai trò (ticket 0046, ADR 0032 điểm 6) trong một câu lệnh:
     * không xóa vật lý, không đụng mapping đã thu hồi từ trước (giữ nguyên {@code deleted_at}) và không đụng bảng {@code permissions}.
     *
     * @return số mapping vừa chuyển sang thu hồi
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update identity.role_permissions set deleted_at = :now where role_id = :roleId and deleted_at is null",
            nativeQuery = true)
    int softDeleteActiveByRoleId(@Param("roleId") UUID roleId, @Param("now") Instant now);
}
