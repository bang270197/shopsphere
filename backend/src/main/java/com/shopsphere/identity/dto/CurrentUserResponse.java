package com.shopsphere.identity.dto;

import com.shopsphere.identity.domain.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Thông tin người dùng hiện tại trong {@code data} của {@code GET /api/v1/auth/me} (ticket 0033, ADR 0021). Chỉ các
 * trường của hợp đồng: cố ý không có mật khẩu/bản băm, bộ đếm đăng nhập sai, mốc khóa, mốc xóa mềm, version, quyền hay token.
 *
 * @param id          id tài khoản (claim {@code sub})
 * @param username    tên đăng nhập (giữ nguyên hoa/thường đã đăng ký)
 * @param email       email (giữ nguyên hoa/thường đã đăng ký)
 * @param status      trạng thái tài khoản; luôn {@code ACTIVE} khi trả thành công
 * @param roles       mã các vai trò hiệu lực đọc từ DB, sắp xếp theo mã; rỗng nếu chưa có vai trò
 * @param createdAt   thời điểm tạo tài khoản (UTC)
 * @param lastLoginAt thời điểm đăng nhập thành công gần nhất (UTC); {@code null} nếu chưa từng đăng nhập
 */
public record CurrentUserResponse(UUID id, String username, String email, UserStatus status, List<String> roles,
        Instant createdAt, Instant lastLoginAt) {
}
