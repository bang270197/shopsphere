package com.shopsphere.identity.service;

/** Tiện ích nội bộ của service: cắt dữ liệu client cho vừa độ rộng cột trước khi lưu. */
final class ColumnText {

    /** Cột {@code ip_address} (cả {@code refresh_tokens} lẫn {@code user_security_events}) dài tối đa 45. */
    static final int MAX_IP_LENGTH = 45;

    /** Cột {@code user_agent} (cả hai bảng) dài tối đa 500. */
    static final int MAX_USER_AGENT_LENGTH = 500;

    /** Lớp tiện ích chỉ có hàm tĩnh, không tạo đối tượng. */
    private ColumnText() {
    }

    /** Cắt còn tối đa {@code max} ký tự; {@code null} giữ nguyên. */
    static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
