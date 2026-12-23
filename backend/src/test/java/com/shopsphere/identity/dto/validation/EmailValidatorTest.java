package com.shopsphere.identity.dto.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Unit test {@link EmailValidator}: định dạng, tên miền có dấu chấm, tối đa 255 ký tự (TC-21..TC-24). */
class EmailValidatorTest {

    private final EmailValidator validator = new EmailValidator();

    /** null và rỗng hợp lệ ở validator (để {@code @NotBlank} lo). */
    @ParameterizedTest
    @NullAndEmptySource
    void nullAndEmptyAreValid(String value) {
        assertThat(validator.isValid(value, null)).isTrue();
    }

    /** Email hợp lệ, giữ hoa/thường, có dấu chấm, dấu cộng, tên miền con. */
    @ParameterizedTest
    @ValueSource(strings = {"customer01@example.com", "User@example.com", "first.last+tag@mail.example.co.uk",
            "a_b-c@x-y.com"})
    void acceptsValidEmails(String value) {
        assertThat(validator.isValid(value, null)).isTrue();
    }

    /** Các dạng sai: thiếu miền, miền không có dấu chấm, khoảng trắng, thiếu phần local, hai @, không có @. */
    @ParameterizedTest
    @ValueSource(strings = {"user@", "user@localhost", "a b@x.com", "@x.com", "user@@x.com", "user.x.com",
            "user@x..com", "user@.com", "user@x.com.", ".user@x.com", "user.@x.com", "us..er@x.com", "user@-x.com",
            "user@x.c om", "tên@x.com"})
    void rejectsInvalidEmails(String value) {
        assertThat(validator.isValid(value, null)).isFalse();
    }

    /** Biên 255 ký tự hợp lệ, 256 thì không. */
    @Test
    void enforcesMaxLength255() {
        String domain = "@" + "d".repeat(60) + "." + "e".repeat(60) + ".com";
        String ok = "a".repeat(255 - domain.length()) + domain;
        assertThat(ok).hasSize(255);
        assertThat(validator.isValid(ok, null)).isTrue();
        assertThat(validator.isValid("a" + ok, null)).isFalse();
    }
}
