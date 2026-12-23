package com.shopsphere.identity.dto;

import com.shopsphere.identity.domain.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Dữ liệu trả về khi đăng ký thành công (nằm trong {@code data} của {@code ApiResponse}). Cố ý không có mật khẩu, bản
 * băm, token, số điện thoại hay thông tin quản trị nội bộ.
 *
 * @param id        id tài khoản mới
 * @param username  tên đăng nhập (giữ nguyên hoa/thường đã gửi)
 * @param email     email (giữ nguyên hoa/thường đã gửi)
 * @param fullName  họ và tên
 * @param status    trạng thái tài khoản, luôn {@code ACTIVE} khi mới tạo
 * @param roles     mã các vai trò, luôn {@code ["CUSTOMER"]}
 * @param createdAt thời điểm tạo (UTC)
 */
public record RegisterResponse(UUID id, String username, String email, String fullName, UserStatus status,
        List<String> roles, Instant createdAt) {
}
