package com.shopsphere.identity.dto.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.regex.Pattern;

/** Kiểm tra số điện thoại: đúng 10 chữ số ASCII, bắt đầu bằng 0 (khớp check {@code ck_users_phone} ở DB). */
public class PhoneValidator implements ConstraintValidator<ValidPhone, String> {

    private static final Pattern PHONE = Pattern.compile("^0[0-9]{9}$");

    /** {@inheritDoc} */
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        return PHONE.matcher(value).matches();
    }
}
