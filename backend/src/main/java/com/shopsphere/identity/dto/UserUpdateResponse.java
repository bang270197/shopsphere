package com.shopsphere.identity.dto;

import com.shopsphere.identity.domain.UserStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Kết quả gọn trong {@code data} của {@code PATCH /api/v1/users/{id}} (ticket 0041, ADR 0027 điểm 1). Chỉ sáu trường của
 * hợp đồng v2.0: cố ý không có vai trò, mốc tạo, mốc đăng nhập, mốc đổi mật khẩu, bản băm mật khẩu, bộ đếm, mốc khóa, mốc xóa
 * mềm, version, token (client cần chi tiết thì gọi {@code GET /users/{id}}, không đổi). Không dùng lại
 * {@link UserDetailResponse} của đường GET.
 *
 * @param id              id tài khoản
 * @param username        tên đăng nhập sau cập nhật
 * @param email           email sau cập nhật
 * @param status          trạng thái sau cập nhật
 * @param updatedAt       thời điểm cập nhật gần nhất (UTC); giữ nguyên giá trị cũ khi request không thay đổi gì
 * @param revokedSessions số refresh token chuyển từ còn hiệu lực sang bị thu hồi <b>trong chính request này</b>; {@code 0}
 *                        khi no-op, chỉ đổi username/email, mở khóa hoặc không còn phiên nào
 */
public record UserUpdateResponse(UUID id, String username, String email, UserStatus status, Instant updatedAt,
        int revokedSessions) {
}
