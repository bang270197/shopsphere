package com.shopsphere.common.persistence;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import java.util.UUID;
import lombok.Getter;
import lombok.ToString;

/**
 * Gốc của mọi entity có khóa chính {@code id} kiểu UUID (mọi bảng của module identity theo ADR 0009).
 * Id do Hibernate sinh khi lưu lần đầu; bảng cũng có {@code DEFAULT gen_random_uuid()} cho dữ liệu seed và SQL thuần.
 * Cố ý <b>không</b> định nghĩa {@code equals/hashCode} (ADR 0008): entity so sánh theo danh tính đối tượng.
 */
@MappedSuperclass
@Getter
@ToString(onlyExplicitlyIncluded = true)
public abstract class BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @ToString.Include
    private UUID id;
}
