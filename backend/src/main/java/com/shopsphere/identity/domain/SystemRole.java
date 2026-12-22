package com.shopsphere.identity.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * Ba vai trò hệ thống được seed sẵn trong bảng {@code roles} (không được xóa hay đổi mã).
 * {@code Role.code} vẫn là {@code String} vì vai trò khác có thể tạo động sau này; enum này dùng để so sánh an toàn
 * ({@link #matches(String)}, {@link #fromCode(String)}). Mã chuỗi lưu trong {@code code}, không dựa vào {@code name()}.
 */
public enum SystemRole {
    /** Khách hàng mua sắm. */
    CUSTOMER("CUSTOMER"),
    /** Nhân viên vận hành cửa hàng. */
    STAFF("STAFF"),
    /** Quản trị viên, đặc quyền cao nhất. */
    ADMIN("ADMIN");

    private final String code;

    /** Gán mã chuỗi lưu trong DB. */
    SystemRole(String code) {
        this.code = code;
    }

    /** Mã vai trò đúng như lưu ở cột {@code roles.code}. */
    public String getCode() {
        return code;
    }

    /** So sánh một mã vai trò dạng chuỗi (ví dụ {@code Role.getCode()}) với vai trò hệ thống này. */
    public boolean matches(String otherCode) {
        return code.equals(otherCode);
    }

    /** Tìm vai trò hệ thống theo mã chuỗi; rỗng nếu mã không thuộc vai trò hệ thống nào. */
    public static Optional<SystemRole> fromCode(String code) {
        return Arrays.stream(values()).filter(r -> r.matches(code)).findFirst();
    }
}
