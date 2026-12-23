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
 * Việc gán một vai trò cho một người dùng (bảng {@code identity.user_roles}). Có id UUID riêng, thu hồi bằng
 * {@code markDeleted} (xóa mềm); sau khi thu hồi có thể gán lại bằng một dòng mới.
 * {@code userId}/{@code roleId} là cột thường (không phải quan hệ JPA) để truy vấn rõ ràng và không nạp thừa.
 */
@Entity
@Table(schema = "identity", name = "user_roles")
@SQLRestriction("deleted_at IS NULL")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserRole extends SoftDeletableEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "role_id", nullable = false, updatable = false)
    private UUID roleId;

    /** Thời điểm gán vai trò; null cho đến khi lưu lần đầu (do {@code @PrePersist} đặt). */
    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    /** Id người thực hiện việc gán (tham chiếu logic, không có khóa ngoại); null khi hệ thống tự gán. */
    @Column(name = "assigned_by", updatable = false)
    private UUID assignedBy;

    /** Tạo bản ghi gán vai trò; {@code assignedBy} null khi hệ thống tự gán. */
    public UserRole(@NonNull UUID userId, @NonNull UUID roleId, UUID assignedBy) {
        this.userId = userId;
        this.roleId = roleId;
        this.assignedBy = assignedBy;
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
