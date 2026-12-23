package com.shopsphere.identity.dto.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Unit test {@link PhoneValidator}: đúng 10 chữ số ASCII bắt đầu bằng 0 (TC-36). */
class PhoneValidatorTest {

    private final PhoneValidator validator = new PhoneValidator();

    /** null và rỗng hợp lệ ở validator (để {@code @NotBlank} lo). */
    @ParameterizedTest
    @NullAndEmptySource
    void nullAndEmptyAreValid(String value) {
        assertThat(validator.isValid(value, null)).isTrue();
    }

    /** Số hợp lệ. */
    @ParameterizedTest
    @ValueSource(strings = {"0912345678", "0000000000", "0987654321"})
    void acceptsValidPhones(String value) {
        assertThat(validator.isValid(value, null)).isTrue();
    }

    /** 9 số, 11 số, không bắt đầu 0, có chữ, có khoảng trắng, chữ số không phải ASCII. */
    @ParameterizedTest
    @ValueSource(strings = {"091234567", "09123456789", "1912345678", "09123456a8", "0912 345 678", "+84912345678",
            "০912345678"})
    void rejectsInvalidPhones(String value) {
        assertThat(validator.isValid(value, null)).isFalse();
    }
}
