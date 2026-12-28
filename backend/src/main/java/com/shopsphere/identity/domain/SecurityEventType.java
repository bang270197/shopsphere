package com.shopsphere.identity.domain;

/**
 * Loại sự kiện bảo mật (cột {@code user_security_events.event_type}), 24 giá trị: 10 giá trị của thiết kế v1.0,
 * {@code USER_REGISTERED} (ADR 0011, 0015), 11 giá trị bổ sung theo ADR 0013 (nguyên tắc 6: audit mọi thao tác bảo mật quan trọng) và
 * {@code USERNAME_CHANGED}, {@code EMAIL_CHANGED} của ADR 0026 (24 giá trị).
 * DB không check cột này vì danh sách còn mở rộng; thêm giá trị mới ở đây khi có chức năng tương ứng.
 */
public enum SecurityEventType {
    /** Đăng nhập thành công. */
    LOGIN_SUCCESS,
    /** Đăng nhập thất bại. */
    LOGIN_FAILED,
    /** Đăng xuất. */
    LOGOUT,
    /** Đổi mật khẩu. */
    PASSWORD_CHANGED,
    /** Đặt lại mật khẩu. */
    PASSWORD_RESET,
    /** Khóa tài khoản. */
    ACCOUNT_LOCKED,
    /** Mở khóa tài khoản. */
    ACCOUNT_UNLOCKED,
    /** Vô hiệu hóa tài khoản. */
    ACCOUNT_DISABLED,
    /** Gán vai trò cho người dùng. */
    ROLE_ASSIGNED,
    /** Thu hồi vai trò khỏi người dùng. */
    ROLE_REVOKED,
    /** Đăng ký tài khoản mới. */
    USER_REGISTERED,
    /** Tạo tài khoản ADMIN đầu tiên bằng cơ chế bootstrap (ADR 0012). */
    ADMIN_BOOTSTRAPPED,
    /** Kích hoạt (mở lại) tài khoản. */
    ACCOUNT_ACTIVATED,
    /** Xóa mềm tài khoản. */
    ACCOUNT_DELETED,
    /** Tạo vai trò mới. */
    ROLE_CREATED,
    /** Cập nhật thông tin vai trò. */
    ROLE_UPDATED,
    /** Xóa mềm vai trò. */
    ROLE_DELETED,
    /** Gán quyền cho vai trò. */
    ROLE_PERMISSION_GRANTED,
    /** Thu hồi quyền khỏi vai trò. */
    ROLE_PERMISSION_REVOKED,
    /** Truy cập bị từ chối do thiếu quyền (ghi bằng transaction độc lập). */
    ACCESS_DENIED,
    /** Làm mới access token bằng refresh token thành công. */
    TOKEN_REFRESHED,
    /** Phát hiện dùng lại refresh token đã bị thay thế (nghi bị đánh cắp), cả chuỗi bị thu hồi. */
    TOKEN_REUSE_DETECTED,
    /** ADMIN đổi tên đăng nhập của người dùng (ADR 0026). */
    USERNAME_CHANGED,
    /** ADMIN đổi email của người dùng (ADR 0026). */
    EMAIL_CHANGED
}
