package com.shopsphere.identity.domain;

/**
 * Loại sự kiện bảo mật (cột {@code user_security_events.event_type}), 11 giá trị: 10 giá trị của thiết kế v1.0 và {@code REGISTERED} (ADR 0011).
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
    REGISTERED
}
