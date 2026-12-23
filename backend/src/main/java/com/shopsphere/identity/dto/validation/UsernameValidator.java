package com.shopsphere.identity.dto.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Kiểm tra username: 4 đến 50 ký tự ASCII {@code A-Za-z0-9_.}, bắt đầu và kết thúc bằng chữ hoặc số, không thuộc danh
 * sách tên dành riêng (không phân biệt hoa/thường). Giá trị đã được cắt khoảng trắng ở {@code RegisterRequest}.
 */
public class UsernameValidator implements ConstraintValidator<ValidUsername, String> {

    /** Tên dành riêng, không ai được đăng ký (ADR 0015 điểm 12). */
    static final Set<String> RESERVED = Set.of("admin", "administrator", "root", "system", "support", "staff",
            "shopsphere");

    /** Chữ/số ở hai đầu, ở giữa thêm được dấu gạch dưới và dấu chấm; độ dài kiểm riêng. */
    private static final Pattern SHAPE = Pattern.compile("^[A-Za-z0-9](?:[A-Za-z0-9_.]*[A-Za-z0-9])?$");

    private static final int MIN_LENGTH = 4;
    private static final int MAX_LENGTH = 50;

    /** {@inheritDoc} Báo {@code USERNAME_RESERVED} riêng cho tên dành riêng, còn lại dùng thông điệp mặc định. */
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        if (value.length() < MIN_LENGTH || value.length() > MAX_LENGTH || !SHAPE.matcher(value).matches()) {
            return false;
        }
        if (RESERVED.contains(value.toLowerCase(Locale.ROOT))) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate("USERNAME_RESERVED").addConstraintViolation();
            return false;
        }
        return true;
    }
}
