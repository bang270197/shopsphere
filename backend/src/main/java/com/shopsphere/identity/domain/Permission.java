package com.shopsphere.identity.domain;

import com.shopsphere.common.persistence.SoftDeletableAuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Một quyền nhỏ nhất mà backend kiểm tra (bảng {@code identity.permissions}), mã dạng {@code resource:action}.
 * {@code code} là chuỗi (không phải enum) vì module khác thêm quyền mới bằng migration; 12 quyền seed xem {@link PermissionCode}.
 */
@Entity
@Table(schema = "identity", name = "permissions")
@SQLRestriction("deleted_at IS NULL")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Permission extends SoftDeletableAuditableEntity {

    /** Mã quyền, luôn bằng {@code resource:action}; duy nhất trong các quyền chưa xóa. */
    @Column(nullable = false)
    private String code;

    /** Tên hiển thị. */
    @Column(nullable = false)
    private String name;

    /** Tài nguyên, ví dụ {@code order}. */
    @Column(nullable = false)
    private String resource;

    /** Hành động, ví dụ {@code read_own}. */
    @Column(nullable = false)
    private String action;

    @Column
    private String description;
}
