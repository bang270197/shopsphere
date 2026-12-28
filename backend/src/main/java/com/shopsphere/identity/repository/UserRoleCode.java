package com.shopsphere.identity.repository;

import java.util.UUID;

/**
 * Một dòng kết quả "user này đang có vai trò mã này" của truy vấn gộp (ticket 0038): chỉ liên kết còn hiệu lực với vai
 * trò chưa xóa mềm. Dùng để dựng {@code roles} của cả trang user bằng một truy vấn, tránh N+1.
 *
 * @param userId id người dùng
 * @param code   mã vai trò hiệu lực
 */
public record UserRoleCode(UUID userId, String code) {
}
