package com.shopsphere.identity.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Ràng buộc identifier đăng nhập (username hoặc email) của {@code POST /auth/login}, xử lý ở
 * {@link IdentifierValidator}. {@code null} hợp lệ để {@code @NotNull} báo thiếu; {@code message} là tên một
 * {@code ErrorCode}.
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = IdentifierValidator.class)
public @interface ValidIdentifier {

    /** Mã thông điệp mặc định (tên một {@code ErrorCode}). */
    String message() default "IDENTIFIER_INVALID";

    /** Nhóm validation. */
    Class<?>[] groups() default {};

    /** Payload tùy chọn. */
    Class<? extends Payload>[] payload() default {};
}
