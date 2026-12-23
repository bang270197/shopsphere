package com.shopsphere.identity.dto.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.nio.charset.StandardCharsets;

/**
 * Kiểm tra mật khẩu: tối thiểu 8 ký tự (đếm code point) và tối đa 72 <b>byte UTF-8</b> (giới hạn của BCrypt, không tự
 * cắt). Mật khẩu không bao giờ bị cắt khoảng trắng nên khoảng trắng tính như mọi ký tự. Không có yêu cầu độ phức tạp.
 * Surrogate lẻ cũng bị từ chối ({@code PASSWORD_INVALID}) vì mã hóa UTF-8 sẽ đổi nó thành {@code ?} rồi mới băm (mật khẩu bị đổi thầm lặng). Ký tự NUL bị từ chối ({@code PASSWORD_INVALID}): BCrypt của Spring không cắt tại NUL (đã đo) nhưng các triển khai C/PHP
 * có, nên chặn để hash luôn xác minh được ở mọi nơi; ký tự điều khiển khác vẫn được phép. Khác các validator khác, chuỗi toàn khoảng trắng vẫn được kiểm độ dài (không coi là "trống"); chỉ {@code null} hợp lệ.
 */
public class PasswordValidator implements ConstraintValidator<ValidPassword, String> {

    private static final int MIN_CHARACTERS = 8;
    private static final int MAX_BYTES = 72;

    /** {@inheritDoc} Báo {@code PASSWORD_INVALID}, {@code PASSWORD_TOO_SHORT} hoặc {@code PASSWORD_TOO_LONG}. */
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        if (value.indexOf('\u0000') >= 0 || UnicodeText.hasLoneSurrogate(value)) {
            return reject(context, "PASSWORD_INVALID");
        }
        if (value.codePointCount(0, value.length()) < MIN_CHARACTERS) {
            return reject(context, "PASSWORD_TOO_SHORT");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return reject(context, "PASSWORD_TOO_LONG");
        }
        return true;
    }

    /** Thay thông điệp mặc định bằng mã thông điệp cụ thể rồi báo vi phạm. */
    private static boolean reject(ConstraintValidatorContext context, String messageCode) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(messageCode).addConstraintViolation();
        return false;
    }
}
