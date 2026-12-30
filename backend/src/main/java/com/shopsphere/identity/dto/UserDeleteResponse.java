package com.shopsphere.identity.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Kết quả gọn trong {@code data} của {@code DELETE /api/v1/users/{id}} (ticket 0042, ADR 0028 điểm 8). Đúng bốn trường của
 * hợp đồng: cố ý không có username, email, vai trò hay bất kỳ dữ liệu cá nhân nào của user đã xóa.
 *
 * @param id              id tài khoản vừa xóa mềm
 * @param deleted         luôn {@code true} khi trả thành công (chỉ trả sau khi transaction commit)
 * @param deletedAt       giá trị đã ghi vào cột {@code deleted_at} (UTC, độ chính xác mili giây)
 * @param revokedSessions số refresh token chuyển sang bị thu hồi <b>trong chính request này</b>; {@code 0} khi không còn phiên nào
 */
public record UserDeleteResponse(UUID id, boolean deleted, Instant deletedAt, int revokedSessions) {

    /** Dựng kết quả thành công ({@code deleted = true}). */
    public static UserDeleteResponse of(UUID id, Instant deletedAt, int revokedSessions) {
        return new UserDeleteResponse(id, true, deletedAt, revokedSessions);
    }
}
