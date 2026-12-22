package com.shopsphere.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import java.time.Instant;
import lombok.Getter;

/**
 * Lớp cha cho entity có id UUID, cả mốc tạo và mốc sửa cuối (cột {@code created_at}, {@code updated_at}).
 * Khi tạo, {@code updatedAt} bằng đúng {@code createdAt}; mỗi lần bản ghi thay đổi, {@code updatedAt} được cập nhật.
 */
@MappedSuperclass
@Getter
public abstract class AuditableEntity extends CreatedAtEntity {

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Đặt {@code updatedAt} bằng {@code createdAt} khi lưu lần đầu (callback của lớp cha chạy trước nên {@code createdAt} đã có). */
    @PrePersist
    void initUpdatedAt() {
        updatedAt = getCreatedAt();
    }

    /** Cập nhật {@code updatedAt} mỗi khi bản ghi thay đổi. */
    @PreUpdate
    void touchUpdatedAt() {
        updatedAt = Instant.now();
    }
}
