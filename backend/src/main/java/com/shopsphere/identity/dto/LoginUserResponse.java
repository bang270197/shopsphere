package com.shopsphere.identity.dto;

import com.shopsphere.identity.domain.UserStatus;
import java.util.List;
import java.util.UUID;

/**
 * Thông tin người dùng trong response đăng nhập (ADR 0019): chỉ các trường của hợp đồng. Cố ý không có mật khẩu, bản
 * băm, bộ đếm đăng nhập sai, mốc khóa, mốc xóa mềm, họ tên hay số điện thoại.
 *
 * @param id       id tài khoản
 * @param username tên đăng nhập (giữ nguyên hoa/thường đã đăng ký)
 * @param email    email (giữ nguyên hoa/thường đã đăng ký)
 * @param status   trạng thái tài khoản, luôn {@code ACTIVE} khi đăng nhập thành công
 * @param roles    mã các vai trò hiệu lực, sắp xếp theo mã
 */
public record LoginUserResponse(UUID id, String username, String email, UserStatus status, List<String> roles) {
}
