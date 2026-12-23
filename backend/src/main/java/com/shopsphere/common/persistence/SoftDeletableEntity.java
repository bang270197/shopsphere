package com.shopsphere.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import lombok.Getter;

/**
 * Lớp cha cho entity có xóa mềm nhưng <b>không</b> có {@code created_at}/{@code updated_at}
 * (bảng nối {@code user_roles}, {@code role_permissions}: chỉ có {@code assigned_at} riêng và {@code deleted_at}).
 * Bản ghi "hiện hành" là bản ghi có {@code deletedAt == null}; entity xóa mềm của identity gắn
 * {@code @SQLRestriction("deleted_at IS NULL")} (ADR 0013) nên truy vấn thông thường không thấy bản ghi đã xóa.
 */
@MappedSuperclass
@Getter
public abstract class SoftDeletableEntity extends BaseEntity {

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Đánh dấu bản ghi đã xóa (thu hồi) logic tại thời điểm cho trước; không xóa vật lý. */
    public void markDeleted(Instant at) {
        this.deletedAt = at;
    }

    /** Cho biết bản ghi đã bị xóa mềm hay chưa. */
    public boolean isDeleted() {
        return deletedAt != null;
    }
}
