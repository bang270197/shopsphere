package com.shopsphere.identity.dto;

import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.UserStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/**
 * Tham số truy vấn của {@code GET /api/v1/users} (ticket 0038, ADR 0024). Bind từ query string; {@code status} và
 * {@code role} là enum nên giá trị lạ hoặc sai chữ hoa/thường bị từ chối ở bước bind, {@code page}/{@code size} không
 * phải số nguyên cũng vậy (cùng thành {@code 400 VALIDATION_ERROR}). Không có tham số sắp xếp: thứ tự cố định ở repository.
 * Tham số lạ (ví dụ {@code sort}) bị bỏ qua. {@code message} của constraint là tên {@code ErrorCode} (conventions mục 5).
 *
 * @param page    trang, bắt đầu từ 0 (mặc định 0)
 * @param size    số user mỗi trang, 1..100 (mặc định 20)
 * @param keyword từ khóa tìm theo username hoặc email, đã cắt khoảng trắng; {@code null} nếu không có hoặc rỗng;
 *                tối đa 100 ký tự (code point) sau khi cắt, vượt thì {@code 400 VALIDATION_ERROR}; không được chứa
 *                ký tự NUL (Postgres từ chối)
 * @param status  lọc theo cột {@code users.status} (ADR 0024 điểm 3); {@code null} nếu không lọc
 * @param role    lọc theo mã vai trò hệ thống đang hiệu lực; {@code null} nếu không lọc
 */
public record UserListQuery(
        @Min(value = 0, message = "VALIDATION_ERROR") Integer page,
        @Min(value = 1, message = "VALIDATION_ERROR") @Max(value = 100, message = "VALIDATION_ERROR") Integer size,
        @Pattern(regexp = "[^\\u0000]{0,100}", message = "VALIDATION_ERROR") String keyword, UserStatus status,
        SystemRole role) {

    /** Mặc định page = 0, size = 20; cắt khoảng trắng keyword, rỗng thì coi như không có. */
    public UserListQuery {
        page = page == null ? Integer.valueOf(0) : page;
        size = size == null ? Integer.valueOf(20) : size;
        String stripped = keyword == null ? null : keyword.strip();
        keyword = stripped == null || stripped.isEmpty() ? null : stripped;
    }
}
