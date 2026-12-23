package com.shopsphere.identity.domain;

import com.shopsphere.common.persistence.SoftDeletableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;

/**
 * Việc gán một quyền cho một vai trò (bảng {@code identity.role_permissions}). Có id UUID riêng, thu hồi bằng
 * {@code markDeleted} (xóa mềm). {@code roleId}/{@code permissionId} là cột thường (không phải quan hệ JPA).
 */
@Entity
@Table(schema = "identity", name = "role_permissions")
@SQLRestriction("deleted_at IS NULL")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RolePermission extends SoftDeletableEntity {

    @Column(name = "role_id", nullable = false, updatable = false)
    private UUID roleId;

    @Column(name = "permission_id", nullable = false, updatable = false)
    private UUID permissionId;

    /** Thời điểm gán quyền; null cho đến khi lưu lần đầu (do {@code @PrePersist} đặt). */
    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    /** Tạo bản ghi gán quyền cho vai trò. */
    public RolePermission(@NonNull UUID roleId, @NonNull UUID permissionId) {
        this.roleId = roleId;
        this.permissionId = permissionId;
    }

    /** Đặt {@code assignedAt} ngay trước lần lưu đầu tiên nếu chưa có giá trị. */
    @PrePersist
    void initAssignedAt() {
        if (assignedAt == null) {
            assignedAt = Instant.now();
        }
    }

    /** Còn hiệu lực hay không (chưa bị thu hồi, tức {@code deletedAt == null}). */
    public boolean isActive() {
        return !isDeleted();
    }

    /** Thu hồi bản ghi gán tại thời điểm cho trước (xóa mềm). */
    public void revoke(@NonNull Instant at) {
        markDeleted(at);
    }
}
