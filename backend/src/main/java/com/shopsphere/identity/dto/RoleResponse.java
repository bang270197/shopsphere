package com.shopsphere.identity.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Một vai trò trong {@code data} của {@code GET /api/v1/roles} (ticket 0043, ADR 0029). Chỉ các trường của hợp đồng: cố ý
 * không có danh sách quyền, mốc xóa mềm, version hay thông tin audit.
 *
 * @param id          id vai trò
 * @param code        mã vai trò, duy nhất trong các vai trò chưa xóa
 * @param name        tên hiển thị
 * @param description mô tả; {@code null} nếu chưa có
 * @param isSystem    {@code true} nếu là vai trò hệ thống, {@code false} nếu là vai trò tùy chỉnh
 * @param isAssignable {@code true} nếu vai trò được phép gán cho người dùng (trả đúng giá trị trong DB)
 * @param createdAt   thời điểm tạo (UTC)
 * @param updatedAt   thời điểm cập nhật gần nhất (UTC)
 */
public record RoleResponse(UUID id, String code, String name, String description, boolean isSystem,
        boolean isAssignable, Instant createdAt, Instant updatedAt) {
}
