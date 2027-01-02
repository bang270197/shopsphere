package com.shopsphere.identity.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Kết quả gọn trong {@code data} của {@code DELETE /api/v1/roles/{id}} (ticket 0046, ADR 0032 điểm 8). Đúng ba trường của hợp đồng:
 * cố ý không có mã vai trò, quyền, {@code version} hay entity.
 *
 * @param id        id vai trò vừa xóa mềm
 * @param deleted   luôn {@code true} khi trả thành công (chỉ trả sau khi transaction commit)
 * @param deletedAt giá trị đã ghi vào cột {@code deleted_at} (UTC, độ chính xác mili giây)
 */
public record DeleteRoleResponse(UUID id, boolean deleted, Instant deletedAt) {

    /** Dựng kết quả thành công ({@code deleted = true}). */
    public static DeleteRoleResponse of(UUID id, Instant deletedAt) {
        return new DeleteRoleResponse(id, true, deletedAt);
    }
}
