package com.shopsphere.identity.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Ràng buộc định dạng tên đăng nhập của luồng đăng ký (xử lý ở {@link UsernameValidator}). {@code null} và chuỗi rỗng/chỉ khoảng trắng
 * được coi là hợp lệ để {@code @NotBlank}/{@code @NotNull} báo thiếu; {@code message} là tên một {@code ErrorCode}.
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = UsernameValidator.class)
public @interface ValidUsername {

    /** Mã thông điệp mặc định (tên một {@code ErrorCode}). */
    String message() default "USERNAME_INVALID";

    /** Nhóm validation. */
    Class<?>[] groups() default {};

    /** Payload tùy chọn. */
    Class<? extends Payload>[] payload() default {};
}
