package com.shopsphere.identity.dto.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.regex.Pattern;

/**
 * Kiểm tra email: tối đa 255 ký tự, phần local gồm ký tự ASCII thường gặp (không bắt đầu/kết thúc bằng dấu chấm, không
 * hai dấu chấm liền nhau), tên miền gồm các nhãn chữ-số-gạch nối và <b>bắt buộc có dấu chấm</b> ({@code user@localhost}
 * bị từ chối). Cố ý chặt hơn RFC 5322 để tránh nhận địa chỉ không gửi được thư.
 */
public class EmailValidator implements ConstraintValidator<ValidEmail, String> {

    private static final int MAX_LENGTH = 255;

    /** Local: nhóm ký tự cho phép, tách bằng dấu chấm đơn. Domain: ít nhất hai nhãn, mỗi nhãn tối đa 63 ký tự. */
    private static final Pattern EMAIL = Pattern.compile(
            "^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*"
                    + "@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"
                    + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$");

    /** {@inheritDoc} */
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        return value.length() <= MAX_LENGTH && EMAIL.matcher(value).matches();
    }
}
