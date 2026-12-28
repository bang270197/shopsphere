package com.shopsphere.identity.dto;

import com.shopsphere.identity.domain.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Một user trong {@code data.items} của {@code GET /api/v1/users} (ticket 0038, ADR 0024). Chỉ các trường của hợp
 * đồng: cố ý không có bản băm mật khẩu, bộ đếm đăng nhập sai, mốc khóa, mốc xóa mềm hay thông tin audit.
 *
 * @param id          id tài khoản
 * @param username    tên đăng nhập (giữ nguyên hoa/thường đã đăng ký)
 * @param email       email (giữ nguyên hoa/thường đã đăng ký)
 * @param status      trạng thái theo cột {@code status} (có thể là {@code LOCKED} dù mốc khóa tạm đã qua, ADR 0024 điểm 3)
 * @param roles       mã các vai trò đang hiệu lực, sắp theo mã; rỗng nếu chưa có vai trò
 * @param createdAt   thời điểm tạo tài khoản (UTC)
 * @param lastLoginAt thời điểm đăng nhập thành công gần nhất (UTC); {@code null} nếu chưa từng đăng nhập
 */
public record UserListItemResponse(UUID id, String username, String email, UserStatus status, List<String> roles,
        Instant createdAt, Instant lastLoginAt) {
}
