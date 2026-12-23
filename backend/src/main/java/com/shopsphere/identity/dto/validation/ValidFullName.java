package com.shopsphere.identity.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Ràng buộc họ và tên của luồng đăng ký (xử lý ở {@link FullNameValidator}): 1 đến 150 code point, không chứa ký tự
 * điều khiển (NUL, xuống dòng, tab...). {@code null} hợp lệ để {@code @NotBlank} báo thiếu; {@code message} là tên một
 * {@code ErrorCode}.
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = FullNameValidator.class)
public @interface ValidFullName {

    /** Mã thông điệp mặc định (tên một {@code ErrorCode}). */
    String message() default "FULL_NAME_INVALID";

    /** Nhóm validation. */
    Class<?>[] groups() default {};

    /** Payload tùy chọn. */
    Class<? extends Payload>[] payload() default {};
}
