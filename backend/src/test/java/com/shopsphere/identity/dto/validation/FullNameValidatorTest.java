package com.shopsphere.identity.dto.validation;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintValidatorContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

/**
 * Unit test {@link FullNameValidator}: 1-150 code point, không chứa ký tự điều khiển/NUL, null hợp lệ (TC-53, TC-54).
 */
class FullNameValidatorTest {

    private final FullNameValidator validator = new FullNameValidator();

    /** null hợp lệ ở validator (để {@code @NotBlank} báo thiếu). */
    @Test
    void nullIsValid() {
        assertThat(validator.isValid(null, null)).isTrue();
    }

    /** Chuỗi rỗng hoặc chỉ khoảng trắng bị từ chối (không rỗng sau khi cắt). */
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "　"})
    void rejectsBlank(String value) {
        assertThat(validator.isValid(value, null)).isFalse();
    }

    /** Tên thường, có dấu, có chữ ghép (dấu kết hợp), có khoảng trắng giữa. */
    @ParameterizedTest
    @ValueSource(strings = {"A", "Nguyễn Văn A", "Nguyễn", "O'Brien-Smith Jr.", "李小龍"})
    void acceptsNormalNames(String value) {
        assertThat(validator.isValid(value, null)).isTrue();
    }

    /** NUL, xuống dòng, tab, BEL, DEL, ký tự điều khiển C1 đều bị từ chối. */
    @ParameterizedTest
    @ValueSource(strings = {"A\u0000B", "\u0000", "A\nB", "A\rB", "A\tB", "A\u0007B", "A\u007fB", "A\u0085B"})
    void rejectsControlCharacters(String value) {
        assertThat(validator.isValid(value, null)).isFalse();
    }

    /** Biên theo code point: 150 emoji (300 đơn vị UTF-16) hợp lệ, 151 không; 150 chữ 'a' hợp lệ, 151 không. */
    @Test
    void countsCodePointsNotUtf16Units() {
        assertThat(validator.isValid("😀".repeat(150), null)).isTrue();
        assertThat(validator.isValid("😀".repeat(151), null)).isFalse();
        assertThat(validator.isValid("a".repeat(150), null)).isTrue();
        assertThat(validator.isValid("a".repeat(151), null)).isFalse();
    }

    /** TC-62: chỉ gồm khoảng trắng Unicode (NBSP, U+2007, U+202F, U+3000, U+2003) bị từ chối là "trống" (FIELD_REQUIRED). */
    @ParameterizedTest
    @ValueSource(strings = {"\u00a0", "\u00a0\u00a0", "\u2007", "\u202f", "\u3000", "\u2003 \u00a0", "\u1680"})
    void rejectsUnicodeBlank(String value) {
        ConstraintValidatorContext ctx = context();
        assertThat(validator.isValid(value, ctx)).isFalse();
        Mockito.verify(ctx).buildConstraintViolationWithTemplate("FIELD_REQUIRED");
    }

    /** TC-63: U+2028/U+2029 (tách dòng/đoạn) và ký tự định dạng tàng hình (U+200B, U+FEFF, U+202E, U+00AD, U+2060) bị từ chối. */
    @ParameterizedTest
    @ValueSource(strings = {"A\u2028B", "A\u2029B", "A\u200bB", "A\ufeffB", "A\u202eB", "A\u00adB", "A\u2060B",
            "A\u200eB", "\u200bA", "A\u200b", "A\udb40\udc67B"})
    void rejectsLineSeparatorsAndInvisibleFormatCharacters(String value) {
        assertThat(validator.isValid(value, null)).isFalse();
    }

    /** TC-63: ZWJ nối hai ký tự (emoji ghép, chữ Ấn) và ZWNJ giữa hai chữ (tên Ba Tư) hợp lệ; chữ có dấu/CJK vẫn đạt. */
    @ParameterizedTest
    @ValueSource(strings = {"👩\u200d👩\u200d👧", "👨\u200d⚕\ufe0f", "می\u200cخواهم", "Nguyễn Văn A", "李小龍"})
    void acceptsJoinersBetweenCharacters(String value) {
        assertThat(validator.isValid(value, null)).isTrue();
    }

    /** ZWJ/ZWNJ ở đầu, cuối, liền nhau hoặc cạnh khoảng trắng là tàng hình có thể lạm dụng nên bị từ chối. */
    @ParameterizedTest
    @ValueSource(strings = {"\u200dA", "A\u200d", "A\u200d\u200dB", "A \u200dB", "A\u200d B", "A\u200d\u200cB"})
    void rejectsJoinersThatJoinNothing(String value) {
        assertThat(validator.isValid(value, null)).isFalse();
    }

    /** TC-61: surrogate lẻ (cao không có thấp, thấp đứng một mình, cao ở cuối, thấp rồi cao) bị từ chối; cặp hợp lệ thì không. */
    @ParameterizedTest
    @ValueSource(strings = {"A\ud800B", "A\udc00B", "A\ud800", "\udc00A", "A\udc00\ud800B"})
    void rejectsLoneSurrogates(String value) {
        assertThat(validator.isValid(value, null)).isFalse();
    }

    /** TC-61: cặp surrogate hợp lệ (emoji) vẫn được nhận, kể cả ở đầu và cuối. */
    @Test
    void acceptsValidSurrogatePairs() {
        assertThat(validator.isValid("😀A😀", null)).isTrue();
    }

    /** Context giả để bắt mã thông điệp. */
    private ConstraintValidatorContext context() {
        ConstraintValidatorContext ctx = Mockito.mock(ConstraintValidatorContext.class);
        ConstraintValidatorContext.ConstraintViolationBuilder builder =
                Mockito.mock(ConstraintValidatorContext.ConstraintViolationBuilder.class);
        Mockito.when(ctx.buildConstraintViolationWithTemplate(Mockito.anyString())).thenReturn(builder);
        return ctx;
    }
}
