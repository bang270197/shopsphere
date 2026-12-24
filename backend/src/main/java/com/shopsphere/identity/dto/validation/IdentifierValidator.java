package com.shopsphere.identity.dto.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Kiểm identifier đăng nhập: không rỗng/chỉ khoảng trắng Unicode, tối đa 255 ký tự (đếm code point), không chứa NUL
 * (Postgres không lưu được, sẽ thành lỗi 500) hay surrogate lẻ. Cố ý <b>không</b> kiểm định dạng username/email: đây là
 * đăng nhập nên chỉ chặn dữ liệu không thể khớp và không để lộ quy tắc định dạng. Giá trị đã được cắt khoảng trắng ở
 * constructor của request. {@code null} hợp lệ (để {@code @NotNull} lo).
 */
public class IdentifierValidator implements ConstraintValidator<ValidIdentifier, String> {

    private static final int MAX_CHARACTERS = 255;

    /** {@inheritDoc} */
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        return !UnicodeText.isBlank(value)
                && value.codePointCount(0, value.length()) <= MAX_CHARACTERS
                && value.indexOf('\u0000') < 0
                && !UnicodeText.hasLoneSurrogate(value);
    }
}
