package com.shopsphere.identity.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Ràng buộc định dạng mật khẩu của luồng đăng ký (xử lý ở {@link PasswordValidator}). {@code null} và chuỗi rỗng/chỉ khoảng trắng
 * được coi là hợp lệ để {@code @NotBlank}/{@code @NotNull} báo thiếu (riêng mật khẩu chỉ {@code null}); {@code message} là tên một {@code ErrorCode}.
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = PasswordValidator.class)
public @interface ValidPassword {

    /** Mã thông điệp mặc định (tên một {@code ErrorCode}). */
    String message() default "PASSWORD_TOO_SHORT";

    /** Nhóm validation. */
    Class<?>[] groups() default {};

    /** Payload tùy chọn. */
    Class<? extends Payload>[] payload() default {};
}
