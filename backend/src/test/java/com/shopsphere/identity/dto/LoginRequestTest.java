package com.shopsphere.identity.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit test {@link LoginRequest} (ticket 0031, việc 4): cắt khoảng trắng identifier nhưng không bao giờ cắt mật khẩu,
 * mã thông điệp theo trường, giới hạn 255 ký tự và 8..72 byte, {@code toString()} không lộ gì, JSON chặt.
 * Ánh xạ TC-01..07, TC-12, TC-17, TC-50.
 */
class LoginRequestTest {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    /** Gom vi phạm thành {@code trường → mã thông điệp}. */
    private static Map<String, String> violations(LoginRequest request) {
        return VALIDATOR.validate(request).stream().collect(Collectors.toMap(v -> v.getPropertyPath().toString(),
                ConstraintViolation::getMessage, (a, b) -> a));
    }

    /** Request hợp lệ không có vi phạm. */
    @Test
    void validRequestHasNoViolations() {
        assertThat(violations(new LoginRequest("customer01", "StrongPass123", null, null))).isEmpty();
        assertThat(violations(new LoginRequest("customer01@example.com", "StrongPass123", null, null))).isEmpty();
    }

    /** TC-12: identifier bị cắt khoảng trắng hai đầu (kể cả khoảng trắng Unicode), mật khẩu giữ nguyên từng ký tự. */
    @Test
    void stripsIdentifierButNeverPassword() {
        LoginRequest r = new LoginRequest("  Customer01　 ", "  Pass1234  ", null, null);
        assertThat(r.identifier()).isEqualTo("Customer01");
        assertThat(r.password()).isEqualTo("  Pass1234  ");
    }

    /** TC-01, TC-02: thiếu trường (null) báo {@code FIELD_REQUIRED} đúng trường. */
    @Test
    void missingFieldsAreReported() {
        assertThat(violations(new LoginRequest(null, "StrongPass123", null, null))).containsEntry("identifier", "FIELD_REQUIRED");
        assertThat(violations(new LoginRequest("customer01", null, null, null))).containsEntry("password", "FIELD_REQUIRED");
    }

    /** TC-03: rỗng, chỉ khoảng trắng, chỉ khoảng trắng Unicode (sau khi cắt thành rỗng) báo {@code IDENTIFIER_INVALID}. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\n", "   　"})
    void blankIdentifierIsInvalid(String identifier) {
        assertThat(violations(new LoginRequest(identifier, "StrongPass123", null, null))).containsEntry("identifier",
                "IDENTIFIER_INVALID");
    }

    /** TC-04: 255 ký tự hợp lệ, 256 không; đếm theo ký tự (code point), không phải đơn vị UTF-16. */
    @Test
    void identifierLengthLimitIs255CodePoints() {
        assertThat(violations(new LoginRequest("a".repeat(255), "StrongPass123", null, null))).isEmpty();
        assertThat(violations(new LoginRequest("a".repeat(256), "StrongPass123", null, null))).containsEntry("identifier",
                "IDENTIFIER_INVALID");
        assertThat(violations(new LoginRequest("😀".repeat(255), "StrongPass123", null, null))).isEmpty();
        assertThat(violations(new LoginRequest("😀".repeat(256), "StrongPass123", null, null))).containsEntry("identifier",
                "IDENTIFIER_INVALID");
    }

    /** Identifier chứa NUL (Postgres không lưu được, sẽ gây 500) hoặc surrogate lẻ bị từ chối ở biên. */
    @Test
    void identifierWithNulOrLoneSurrogateIsInvalid() {
        assertThat(violations(new LoginRequest("cus\u0000tomer", "StrongPass123", null, null))).containsEntry("identifier",
                "IDENTIFIER_INVALID");
        assertThat(violations(new LoginRequest("cus\uD83Dtomer", "StrongPass123", null, null))).containsEntry("identifier",
                "IDENTIFIER_INVALID");
    }

    /** TC-17: mật khẩu 7 ký tự báo {@code PASSWORD_TOO_SHORT}; 8 ký tự hợp lệ; không cắt khoảng trắng nên 8 dấu cách hợp lệ. */
    @Test
    void passwordMinimumIsEightCharacters() {
        assertThat(violations(new LoginRequest("customer01", "1234567", null, null))).containsEntry("password",
                "PASSWORD_TOO_SHORT");
        assertThat(violations(new LoginRequest("customer01", "12345678", null, null))).isEmpty();
        assertThat(violations(new LoginRequest("customer01", "        ", null, null))).isEmpty();
    }

    /** TC-05: mật khẩu tối đa 72 byte UTF-8: 72 byte hợp lệ, 73 byte và 37 ký tự 2 byte bị từ chối, không cắt. */
    @Test
    void passwordMaximumIs72Bytes() {
        assertThat(violations(new LoginRequest("customer01", "a".repeat(72), null, null))).isEmpty();
        assertThat(violations(new LoginRequest("customer01", "a".repeat(73), null, null))).containsEntry("password",
                "PASSWORD_TOO_LONG");
        assertThat(violations(new LoginRequest("customer01", "é".repeat(36), null, null))).isEmpty();
        assertThat(violations(new LoginRequest("customer01", "é".repeat(37), null, null))).containsEntry("password",
                "PASSWORD_TOO_LONG");
    }

    /** TC-06: mật khẩu chứa NUL hoặc surrogate lẻ báo {@code PASSWORD_INVALID}. */
    @Test
    void passwordWithNulOrLoneSurrogateIsInvalid() {
        assertThat(violations(new LoginRequest("customer01", "Pass\u0000word123", null, null))).containsEntry("password",
                "PASSWORD_INVALID");
        assertThat(violations(new LoginRequest("customer01", "Pass\uD83Dword123", null, null))).containsEntry("password",
                "PASSWORD_INVALID");
    }

    /** TC-50: {@code toString()} không in mật khẩu cũng không in identifier (có thể là email). */
    @Test
    void toStringRevealsNothing() {
        String text = new LoginRequest("customer01@example.com", "SuperSecret123", null, null).toString();
        assertThat(text).doesNotContain("SuperSecret123").doesNotContain("customer01").doesNotContain("example.com");
        assertThat(text).startsWith("LoginRequest[");
    }

    /** CAP-12 (phần DTO): hai trường CAPTCHA không có ràng buộc validation (thiếu → CAPTCHA_REQUIRED do service quyết định). */
    @Test
    void captchaFieldsAreNotBeanValidated() {
        assertThat(violations(new LoginRequest("customer01", "StrongPass123", null, null))).isEmpty();
        assertThat(violations(new LoginRequest("customer01", "StrongPass123", "rác", ""))).isEmpty();
    }

    /** toString không in captchaId lẫn đáp án CAPTCHA. */
    @Test
    void toStringHidesCaptchaFields() {
        String text = new LoginRequest("customer01", "StrongPass123", "11111111-2222-3333-4444-555555555555", "A7K9PX")
                .toString();
        assertThat(text).doesNotContain("A7K9PX").doesNotContain("11111111");
    }

    /** TC-07: JSON chặt: trường lạ (cố gán {@code role}) bị từ chối khi giải mã (mật khẩu là số kiểm ở test HTTP thật). */
    @Test
    void strictJsonRejectsUnknownFieldsAndCoercion() {
        ObjectMapper mapper = new ObjectMapper()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> mapper.readValue(
                "{\"identifier\":\"a\",\"password\":\"StrongPass123\",\"role\":\"ADMIN\"}", LoginRequest.class))
                .isInstanceOf(JsonMappingException.class);
    }
}
