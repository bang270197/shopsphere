package com.shopsphere.identity.domain;

/**
 * Trạng thái tài khoản (cột {@code users.status}); DB có check constraint cùng tập giá trị này.
 * {@code status} là trạng thái vận hành lâu dài, khác {@code locked_until} (mốc hết khóa tạm).
 */
public enum UserStatus {
    /** Tài khoản hoạt động bình thường. */
    ACTIVE,
    /** Tài khoản đang bị khóa (ví dụ do đăng nhập sai nhiều lần). */
    LOCKED,
    /** Tài khoản bị vô hiệu hóa, không được đăng nhập. */
    DISABLED
}
