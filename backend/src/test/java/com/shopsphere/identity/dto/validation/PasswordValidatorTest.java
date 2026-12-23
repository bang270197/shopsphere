package com.shopsphere.identity.dto.validation;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Unit test {@link PasswordValidator}: tối thiểu 8 ký tự (code point), tối đa 72 byte UTF-8, không trim, null hợp lệ
 * (TC-25, TC-26, TC-29..TC-31).
 */
class PasswordValidatorTest {

    private final PasswordValidator validator = new PasswordValidator();

    /** Context giả ghi nhận mã thông điệp được báo. */
    private ConstraintValidatorContext context() {
        ConstraintValidatorContext ctx = Mockito.mock(ConstraintValidatorContext.class);
        ConstraintViolationBuilder builder = Mockito.mock(ConstraintViolationBuilder.class);
        Mockito.when(ctx.buildConstraintViolationWithTemplate(Mockito.anyString())).thenReturn(builder);
        return ctx;
    }

    /** null hợp lệ để {@code @NotNull} lo. */
    @Test
    void nullIsValid() {
        assertThat(validator.isValid(null, context())).isTrue();
    }

    /** Biên dưới: 7 ký tự sai (PASSWORD_TOO_SHORT), 8 đúng. */
    @Test
    void minimumIsEightCharacters() {
        ConstraintValidatorContext ctx = context();
        assertThat(validator.isValid("1234567", ctx)).isFalse();
        Mockito.verify(ctx).buildConstraintViolationWithTemplate("PASSWORD_TOO_SHORT");
        assertThat(validator.isValid("12345678", context())).isTrue();
    }

    /** Không trim: 8 khoảng trắng đủ 8 ký tự; mật khẩu có khoảng trắng đầu cuối được tính nguyên. */
    @Test
    void doesNotTrim() {
        assertThat(validator.isValid("        ", context())).isTrue();
        assertThat(validator.isValid(" abcdef ", context())).isTrue();
        assertThat(validator.isValid(" abcdef", context())).isFalse();
    }

    /** Biên trên theo byte: ASCII 72 byte đúng, 73 byte sai (PASSWORD_TOO_LONG). */
    @Test
    void maximumIs72Utf8Bytes() {
        assertThat(validator.isValid("a".repeat(72), context())).isTrue();
        ConstraintValidatorContext ctx = context();
        assertThat(validator.isValid("a".repeat(73), ctx)).isFalse();
        Mockito.verify(ctx).buildConstraintViolationWithTemplate("PASSWORD_TOO_LONG");
    }

    /** Đếm theo byte UTF-8, không theo ký tự: 30 ký tự 3 byte = 90 byte bị từ chối; 20 ký tự 3 byte = 60 byte được. */
    @Test
    void countsBytesNotCharacters() {
        assertThat(validator.isValid("€".repeat(30), context())).isFalse();
        assertThat(validator.isValid("€".repeat(20), context())).isTrue();
        assertThat(validator.isValid("€".repeat(24), context())).isTrue(); // đúng 72 byte
        assertThat(validator.isValid("€".repeat(24) + "a", context())).isFalse();
    }

    /** Ký tự ngoài BMP (emoji, 4 byte, 2 code unit) tính là 1 ký tự khi đếm độ dài tối thiểu. */
    @Test
    void countsCodePointsForMinimum() {
        assertThat(validator.isValid("😀".repeat(4), context())).isFalse();
        assertThat(validator.isValid("😀".repeat(8), context())).isTrue();
    }

    /** NUL bị từ chối bằng PASSWORD_INVALID (có thể bị cắt ngầm ở BCrypt C/PHP); ở đầu, giữa và cuối. */
    @Test
    void rejectsNul() {
        for (String pw : new String[] {"abcd\u0000efghij", "\u0000abcdefgh", "abcdefgh\u0000"}) {
            ConstraintValidatorContext ctx = context();
            assertThat(validator.isValid(pw, ctx)).isFalse();
            Mockito.verify(ctx).buildConstraintViolationWithTemplate("PASSWORD_INVALID");
        }
    }

    /** Ký tự điều khiển khác NUL (tab, xuống dòng) vẫn hợp lệ: BCrypt xử lý bình thường, mật khẩu không bị biến đổi. */
    @Test
    void otherControlCharactersAreAllowed() {
        assertThat(validator.isValid("ab\tcd\nefgh", context())).isTrue();
    }

    /** TC-61: surrogate lẻ bị từ chối bằng PASSWORD_INVALID (nếu không sẽ bị mã hóa thành {@code ?} rồi băm); ở mọi vị trí. */
    @Test
    void rejectsLoneSurrogates() {
        for (String pw : new String[] {"abcd\ud800efghij", "abcd\udc00efghij", "abcdefgh\ud800", "\udc00abcdefgh",
                "abcd\udc00\ud800efgh"}) {
            ConstraintValidatorContext ctx = context();
            assertThat(validator.isValid(pw, ctx)).isFalse();
            Mockito.verify(ctx).buildConstraintViolationWithTemplate("PASSWORD_INVALID");
        }
    }

    /** TC-61: cặp surrogate hợp lệ (emoji) vẫn là mật khẩu hợp lệ. */
    @Test
    void acceptsValidSurrogatePairs() {
        assertThat(validator.isValid("pass😀word😀", context())).isTrue();
    }
}
