package com.shopsphere.identity.dto.validation;

/**
 * Tiện ích Unicode dùng chung cho các validator và chuẩn hóa của luồng đăng ký (ticket 0028 Phase 3): phát hiện
 * surrogate lẻ, nhận diện khoảng trắng Unicode (cả NBSP và các dấu cách mà {@code String.strip()} bỏ sót) và cắt hai
 * đầu theo cùng định nghĩa đó.
 */
public final class UnicodeText {

    private UnicodeText() {
    }

    /**
     * Có surrogate lẻ không: đơn vị UTF-16 cao không theo sau bởi đơn vị thấp, hoặc đơn vị thấp không đứng sau đơn vị
     * cao. Chuỗi như vậy không mã hóa được sang UTF-8 (Java thay bằng {@code ?} một cách thầm lặng).
     *
     * @param value chuỗi cần kiểm; {@code null} coi là không có
     * @return {@code true} nếu có ít nhất một surrogate lẻ
     */
    public static boolean hasLoneSurrogate(String value) {
        if (value == null) {
            return false;
        }
        int n = value.length();
        for (int i = 0; i < n; i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 < n && Character.isLowSurrogate(value.charAt(i + 1))) {
                    i++;
                } else {
                    return true;
                }
            } else if (Character.isLowSurrogate(c)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Code point có phải khoảng trắng không: {@link Character#isWhitespace(int)} (dấu cách, tab, xuống dòng...) hoặc
     * {@link Character#isSpaceChar(int)} (nhóm Zs/Zl/Zp: U+00A0, U+2007, U+202F, U+3000, U+2028, U+2029...).
     *
     * @param codePoint code point cần kiểm
     * @return {@code true} nếu là khoảng trắng theo một trong hai định nghĩa
     */
    public static boolean isSpace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }

    /**
     * Chuỗi rỗng hoặc chỉ gồm khoảng trắng Unicode (theo {@link #isSpace(int)}) không.
     *
     * @param value chuỗi cần kiểm
     * @return {@code true} nếu không có code point nào không phải khoảng trắng
     */
    public static boolean isBlank(String value) {
        return value.codePoints().allMatch(UnicodeText::isSpace);
    }

    /**
     * Cắt khoảng trắng Unicode (theo {@link #isSpace(int)}) ở hai đầu; phần giữa giữ nguyên.
     *
     * @param value chuỗi cần cắt; {@code null} giữ nguyên
     * @return chuỗi đã cắt
     */
    public static String strip(String value) {
        if (value == null) {
            return null;
        }
        int start = 0;
        int end = value.length();
        while (start < end && isSpace(value.codePointAt(start))) {
            start += Character.charCount(value.codePointAt(start));
        }
        while (end > start && isSpace(value.codePointBefore(end))) {
            end -= Character.charCount(value.codePointBefore(end));
        }
        return value.substring(start, end);
    }
}
