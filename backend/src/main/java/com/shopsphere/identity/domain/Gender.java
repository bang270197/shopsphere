package com.shopsphere.identity.domain;

/**
 * Giới tính trong hồ sơ khách (cột {@code users.gender}, ADR 0011); lưu bằng chuỗi (STRING).
 * Cột cho phép null (không bắt buộc khai báo) và check constraint {@code ck_users_gender} khớp đúng ba giá trị này.
 */
public enum Gender {
    /** Nam. */
    MALE,
    /** Nữ. */
    FEMALE,
    /** Khác. */
    OTHER
}
