package com.shopsphere.identity.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit test {@link RegisterRequest}: cắt khoảng trắng đúng trường (không bao giờ cắt mật khẩu), Bean Validation trả mã
 * thông điệp đúng theo trường, {@code toString()} không lộ mật khẩu, JSON chặt (TC-07, TC-11..TC-40 phần cấu trúc, TC-33).
 */
class RegisterRequestTest {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    /** Request hợp lệ mẫu dùng làm nền cho các test. */
    private static RegisterRequest valid() {
        return new RegisterRequest("customer01", "customer01@example.com", "StrongPass123", "StrongPass123",
                "Nguyễn Văn A", "0912345678");
    }

    /** Gom vi phạm thành {@code trường → mã thông điệp}. */
    private static Map<String, String> violations(RegisterRequest request) {
        Set<ConstraintViolation<RegisterRequest>> set = VALIDATOR.validate(request);
        return set.stream().collect(Collectors.toMap(v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage,
                (a, b) -> a));
    }

    /** Request hợp lệ không có vi phạm nào. */
    @Test
    void validRequestHasNoViolations() {
        assertThat(violations(valid())).isEmpty();
    }

    /** TC-07: username, email, fullName, phone bị cắt khoảng trắng đầu/cuối, giữ nguyên hoa/thường; mật khẩu giữ nguyên. */
    @Test
    void trimsProfileFieldsButNeverPasswords() {
        RegisterRequest r = new RegisterRequest(" Customer01 ", " Customer@Example.com ", " Pass1234 ", " Pass1234 ",
                " Nguyễn Văn A ", " 0912345678 ");
        assertThat(r.username()).isEqualTo("Customer01");
        assertThat(r.email()).isEqualTo("Customer@Example.com");
        assertThat(r.fullName()).isEqualTo("Nguyễn Văn A");
        assertThat(r.phone()).isEqualTo("0912345678");
        assertThat(r.password()).isEqualTo(" Pass1234 ");
        assertThat(r.confirmPassword()).isEqualTo(" Pass1234 ");
        assertThat(violations(r)).isEmpty();
    }

    /** Trường thiếu (null) hoặc chỉ khoảng trắng đều báo FIELD_REQUIRED (TC-17, TC-23, TC-32, TC-34). */
    @Test
    void missingOrBlankFieldsAreRequired() {
        assertThat(violations(new RegisterRequest(null, null, null, null, null, null)))
                .containsOnlyKeys("username", "email", "password", "confirmPassword", "fullName", "phone")
                .containsValue("FIELD_REQUIRED");
        Map<String, String> blank = violations(new RegisterRequest("   ", "", "StrongPass123", "StrongPass123", " ", ""));
        assertThat(blank).containsOnlyKeys("username", "email", "fullName", "phone");
        assertThat(blank.values()).containsOnly("FIELD_REQUIRED");
    }

    /** Mã thông điệp theo từng trường khi sai định dạng. */
    @Test
    void reportsFieldSpecificMessageCodes() {
        Map<String, String> v = violations(new RegisterRequest("cus", "user@localhost", "short", "short",
                "a".repeat(151), "12345"));
        assertThat(v).containsEntry("username", "USERNAME_INVALID")
                .containsEntry("email", "EMAIL_INVALID")
                .containsEntry("password", "PASSWORD_TOO_SHORT")
                .containsEntry("fullName", "FULL_NAME_INVALID")
                .containsEntry("phone", "PHONE_INVALID");
    }

    /** Username giữ chỗ và mật khẩu quá dài có mã riêng (TC-16, TC-30). */
    @Test
    void reservedUsernameAndLongPasswordHaveDedicatedCodes() {
        Map<String, String> v = violations(new RegisterRequest("Admin", "a@x.com", "a".repeat(73), "a".repeat(73),
                "An", "0912345678"));
        assertThat(v).containsEntry("username", "USERNAME_RESERVED").containsEntry("password", "PASSWORD_TOO_LONG");
    }

    /** fullName đúng 150 ký tự được; 151 không (TC-35). */
    @Test
    void fullNameBoundary() {
        assertThat(violations(new RegisterRequest("customer01", "a@x.com", "StrongPass123", "StrongPass123",
                "a".repeat(150), "0912345678"))).isEmpty();
    }

    /** Lệch mật khẩu không phải lỗi cấu trúc: validation vẫn qua (PASSWORD_MISMATCH do service xét, TC-27/28). */
    @Test
    void mismatchedConfirmPasswordIsNotAStructuralViolation() {
        assertThat(violations(new RegisterRequest("customer01", "a@x.com", "StrongPass123", "Other12345", "An",
                "0912345678"))).isEmpty();
    }

    /** TC-33: {@code toString()} không in mật khẩu hay confirmPassword. */
    @Test
    void toStringNeverPrintsPasswords() {
        String text = new RegisterRequest("customer01", "a@x.com", "S3cretPassw0rd!", "S3cretConfirm0!", "An",
                "0912345678").toString();
        assertThat(text).doesNotContain("S3cretPassw0rd!").doesNotContain("S3cretConfirm0!")
                .contains("customer01");
    }

    /** JSON chặt: trường lạ (ví dụ {@code roles}) làm deserialization thất bại khi bật FAIL_ON_UNKNOWN_PROPERTIES (TC-38, TC-39). */
    @ParameterizedTest
    @ValueSource(strings = {"\"roles\":[\"ADMIN\"]", "\"role\":\"ADMIN\"", "\"status\":\"ADMIN\"", "\"id\":\"x\"",
            "\"deletedAt\":\"2026-01-01T00:00:00Z\""})
    void unknownPropertiesAreRejectedByStrictMapper(String extra) {
        ObjectMapper strict = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        String json = "{\"username\":\"customer01\",\"email\":\"a@x.com\",\"password\":\"StrongPass123\","
                + "\"confirmPassword\":\"StrongPass123\",\"fullName\":\"An\",\"phone\":\"0912345678\"," + extra + "}";
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> strict.readValue(json, RegisterRequest.class))
                .isInstanceOf(JsonMappingException.class);
    }

    /** TC-62: fullName được cắt cả NBSP/U+2007/U+202F/U+3000 ở hai đầu (chữ giữ nguyên); username/email/phone chỉ cắt như cũ. */
    @Test
    void trimsUnicodeSpacesOnlyForFullName() {
        RegisterRequest r = new RegisterRequest("customer01", "a@x.com", "StrongPass123", "StrongPass123",
                "\u00a0\u3000 Nguyễn Văn A\u2007\u202f", "0912345678");
        assertThat(r.fullName()).isEqualTo("Nguyễn Văn A");
        assertThat(violations(r)).isEmpty();
        RegisterRequest other = new RegisterRequest("\u00a0customer01", "a@x.com\u00a0", "StrongPass123",
                "StrongPass123", "An", "\u00a00912345678");
        assertThat(other.username()).isEqualTo("\u00a0customer01");
        assertThat(other.email()).isEqualTo("a@x.com\u00a0");
        assertThat(other.phone()).isEqualTo("\u00a00912345678");
        assertThat(violations(other)).containsKeys("username", "email", "phone");
    }

    /** TC-62: fullName chỉ gồm khoảng trắng Unicode báo FIELD_REQUIRED (qua @NotBlank hoặc validator). */
    @ParameterizedTest
    @ValueSource(strings = {"\u00a0", "\u2007\u202f", "\u3000", " \u00a0 "})
    void unicodeBlankFullNameIsRequired(String fullName) {
        RegisterRequest r = new RegisterRequest("customer01", "a@x.com", "StrongPass123", "StrongPass123", fullName,
                "0912345678");
        assertThat(violations(r)).containsEntry("fullName", "FIELD_REQUIRED");
    }

    /** TC-61: surrogate lẻ trong password báo PASSWORD_INVALID; confirmPassword không có ràng buộc riêng (chỉ lệch thì báo mismatch ở service). */
    @Test
    void loneSurrogateInPasswordIsInvalid() {
        RegisterRequest r = new RegisterRequest("customer01", "a@x.com", "abcd\ud800efghij", "abcd\ud800efghij", "An",
                "0912345678");
        assertThat(violations(r)).containsEntry("password", "PASSWORD_INVALID").doesNotContainKey("confirmPassword");
    }
}
