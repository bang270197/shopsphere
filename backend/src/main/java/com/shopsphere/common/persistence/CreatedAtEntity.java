package com.shopsphere.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import java.time.Instant;
import lombok.Getter;

/**
 * Lớp cha cho entity có id UUID (từ {@code BaseEntity}) và mốc tạo (cột {@code created_at}), ví dụ nhật ký chỉ ghi thêm. Giá trị được đặt khi lưu lần đầu nếu chưa có
 * và không bao giờ đổi sau đó ({@code updatable = false}).
 */
@MappedSuperclass
@Getter
public abstract class CreatedAtEntity extends BaseEntity {

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Dùng khi cần đặt sẵn mốc tạo (ví dụ kiểm soát thứ tự thời gian trong test); {@code null} nghĩa là để lúc lưu tự đặt. */
    protected CreatedAtEntity(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** Dùng cho JPA và lớp con khi không đặt sẵn mốc tạo. */
    protected CreatedAtEntity() {
    }

    /** Đặt {@code createdAt} ngay trước lần lưu đầu tiên nếu chưa có giá trị. */
    @PrePersist
    void initCreatedAt() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
