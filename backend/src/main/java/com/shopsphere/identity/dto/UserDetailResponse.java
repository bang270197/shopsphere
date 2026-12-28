package com.shopsphere.identity.dto;

import com.shopsphere.identity.domain.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Chi tiết một user trong {@code data} của {@code GET /api/v1/users/{id}} (ticket 0039, ADR 0025). Chỉ các trường của
 * hợp đồng: cố ý không có bản băm mật khẩu, bộ đếm đăng nhập sai, mốc khóa, mốc xóa mềm, version, token, phiên hay audit.
 *
 * @param id                id tài khoản
 * @param username          tên đăng nhập (giữ nguyên hoa/thường đã đăng ký)
 * @param email             email (giữ nguyên hoa/thường đã đăng ký)
 * @param status            trạng thái theo cột {@code status} (có thể là {@code LOCKED} dù mốc khóa tạm đã qua, ADR 0025 điểm 6)
 * @param roles             mã các vai trò đang hiệu lực, sắp theo mã; rỗng nếu chưa có vai trò
 * @param createdAt         thời điểm tạo tài khoản (UTC)
 * @param updatedAt         thời điểm cập nhật gần nhất (UTC, cột {@code updated_at})
 * @param lastLoginAt       thời điểm đăng nhập thành công gần nhất (UTC); {@code null} nếu chưa từng đăng nhập
 * @param passwordChangedAt thời điểm đổi mật khẩu gần nhất (UTC); {@code null} nếu chưa đổi
 */
public record UserDetailResponse(UUID id, String username, String email, UserStatus status, List<String> roles,
        Instant createdAt, Instant updatedAt, Instant lastLoginAt, Instant passwordChangedAt) {
}
