package com.shopsphere.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import lombok.Getter;

/**
 * Lớp cha cho entity có đủ mốc tạo, mốc sửa và xóa mềm ({@code created_at}, {@code updated_at}, {@code deleted_at}):
 * bảng {@code users}, {@code roles}, {@code permissions}. Quy ước xóa mềm giống {@code SoftDeletableEntity}.
 * Hai lớp có trường {@code deletedAt} riêng vì Java chỉ cho kế thừa một lớp cha, còn mỗi bảng chỉ được mang đúng cột của nó.
 */
@MappedSuperclass
@Getter
public abstract class SoftDeletableAuditableEntity extends AuditableEntity {

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Đánh dấu bản ghi đã xóa logic tại thời điểm cho trước; không xóa vật lý. */
    public void markDeleted(Instant at) {
        this.deletedAt = at;
    }

    /** Cho biết bản ghi đã bị xóa mềm hay chưa. */
    public boolean isDeleted() {
        return deletedAt != null;
    }
}
