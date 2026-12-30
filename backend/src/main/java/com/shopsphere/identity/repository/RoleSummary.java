package com.shopsphere.identity.repository;

import java.time.Instant;
import java.util.UUID;

/**
 * Một dòng kết quả của truy vấn danh sách vai trò (ticket 0043): đúng tám cột cần cho API, không nạp entity, không quyền,
 * không {@code deleted_at}. Chỉ dùng trong module identity (mapper đổi sang {@code RoleResponse}).
 *
 * @param id          id vai trò
 * @param code        mã vai trò
 * @param name        tên hiển thị
 * @param description mô tả; có thể null
 * @param system      vai trò hệ thống
 * @param assignable  có được gán cho người dùng hay không
 * @param createdAt   thời điểm tạo (UTC)
 * @param updatedAt   thời điểm cập nhật gần nhất (UTC)
 */
public record RoleSummary(UUID id, String code, String name, String description, boolean system, boolean assignable,
        Instant createdAt, Instant updatedAt) {
}
