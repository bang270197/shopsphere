package com.shopsphere.identity.dto.validation;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

/** Unit test {@link UsernameValidator}: biên độ dài, ký tự cho phép, đầu/cuối, tên giữ chỗ (TC-11..TC-16). */
class UsernameValidatorTest {

    private final UsernameValidator validator = new UsernameValidator();

    /** Context giả: ghi lại thông điệp vi phạm tùy biến để kiểm tên giữ chỗ dùng mã riêng. */
    private ConstraintValidatorContext context() {
        ConstraintValidatorContext ctx = Mockito.mock(ConstraintValidatorContext.class);
        ConstraintViolationBuilder builder = Mockito.mock(ConstraintViolationBuilder.class);
        Mockito.when(ctx.buildConstraintViolationWithTemplate(Mockito.anyString())).thenReturn(builder);
        return ctx;
    }

    /** null và rỗng hợp lệ ở validator (để {@code @NotBlank} lo). */
    @ParameterizedTest
    @NullAndEmptySource
    void nullAndEmptyAreValid(String value) {
        assertThat(validator.isValid(value, context())).isTrue();
    }

    /** Username hợp lệ, gồm biên 4 và 50 ký tự, dấu gạch dưới và dấu chấm ở giữa. */
    @ParameterizedTest
    @ValueSource(strings = {"Customer01", "customer_01", "customer.01", "ab12", "a_b.c9", "User.Name_2"})
    void acceptsValidUsernames(String value) {
        assertThat(validator.isValid(value, context())).isTrue();
    }

    /** Biên độ dài: 4 và 50 hợp lệ; 3 và 51 không. */
    @Test
    void enforcesLengthBounds() {
        assertThat(validator.isValid("a".repeat(4), context())).isTrue();
        assertThat(validator.isValid("a".repeat(50), context())).isTrue();
        assertThat(validator.isValid("cus", context())).isFalse();
        assertThat(validator.isValid("a".repeat(51), context())).isFalse();
    }

    /** Khoảng trắng giữa chuỗi, ký tự ngoài ASCII cho phép, và đầu/cuối không phải chữ hoặc số. */
    @ParameterizedTest
    @ValueSource(strings = {"customer 01", "cus@01", "user-name", "tên_dùng", "a\tb12", "_user1", "user1.", "..user",
            "....", ".abcd", "abcd_"})
    void rejectsInvalidShapes(String value) {
        assertThat(validator.isValid(value, context())).isFalse();
    }

    /** Tên giữ chỗ bị từ chối không phân biệt hoa/thường; username chứa tên giữ chỗ ở giữa vẫn được. */
    @ParameterizedTest
    @ValueSource(strings = {"admin", "Admin", "ROOT", "Support", "ShopSphere", "staff", "system", "administrator"})
    void rejectsReservedNamesCaseInsensitively(String value) {
        ConstraintValidatorContext ctx = context();
        assertThat(validator.isValid(value, ctx)).isFalse();
        Mockito.verify(ctx).buildConstraintViolationWithTemplate("USERNAME_RESERVED");
    }

    /** Tên chỉ <em>chứa</em> tên giữ chỗ không bị coi là giữ chỗ. */
    @Test
    void reservedNameAsSubstringIsAllowed() {
        assertThat(validator.isValid("admin01", context())).isTrue();
        assertThat(validator.isValid("my_root", context())).isTrue();
    }
}
