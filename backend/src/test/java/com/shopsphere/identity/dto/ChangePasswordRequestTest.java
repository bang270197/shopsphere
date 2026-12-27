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

/** Đơn vị cho {@link ChangePasswordRequest} (ticket 0034): không trim, mã thông điệp theo trường, 8..72 byte, toString sạch. CP-08..11, CP-19, CP-27. */
class ChangePasswordRequestTest {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private static Map<String, String> violations(ChangePasswordRequest r) {
        return VALIDATOR.validate(r).stream().collect(Collectors.toMap(v -> v.getPropertyPath().toString(),
                ConstraintViolation::getMessage, (a, b) -> a));
    }

    /** Hợp lệ: không vi phạm; khoảng trắng đầu/cuối được giữ nguyên. */
    @Test
    void validRequestKeepsEverySpace() {
        ChangePasswordRequest r = new ChangePasswordRequest(" Old Pass ", "  New Pass 12  ", "  New Pass 12  ");
        assertThat(violations(r)).isEmpty();
        assertThat(r.currentPassword()).isEqualTo(" Old Pass ");
        assertThat(r.newPassword()).isEqualTo("  New Pass 12  ");
    }

    /** CP-08: null hoặc rỗng → FIELD_REQUIRED đúng trường (mật khẩu hiện tại gồm toàn khoảng trắng vẫn hợp lệ). */
    @Test
    void missingFieldsAreReported() {
        assertThat(violations(new ChangePasswordRequest(null, "NewPassword2", "NewPassword2")))
                .containsEntry("currentPassword", "FIELD_REQUIRED");
        assertThat(violations(new ChangePasswordRequest("", "NewPassword2", "NewPassword2")))
                .containsEntry("currentPassword", "FIELD_REQUIRED");
        assertThat(violations(new ChangePasswordRequest("   ", "NewPassword2", "NewPassword2"))).isEmpty();
        assertThat(violations(new ChangePasswordRequest("Old", null, "x"))).containsEntry("newPassword", "FIELD_REQUIRED");
        assertThat(violations(new ChangePasswordRequest("Old", "NewPassword2", null)))
                .containsEntry("confirmNewPassword", "FIELD_REQUIRED");
    }

    /** CP-09, CP-10: 7 ký tự ngắn, 8 hợp lệ; 72 byte hợp lệ, 73 byte và đa byte vượt 72 byte quá dài. */
    @Test
    void newPasswordLengthRules() {
        assertThat(violations(new ChangePasswordRequest("Old", "1234567", "1234567"))).containsEntry("newPassword",
                "PASSWORD_TOO_SHORT");
        assertThat(violations(new ChangePasswordRequest("Old", "12345678", "12345678"))).isEmpty();
        assertThat(violations(new ChangePasswordRequest("Old", "a".repeat(72), "a".repeat(72)))).isEmpty();
        assertThat(violations(new ChangePasswordRequest("Old", "a".repeat(73), "a"))).containsEntry("newPassword",
                "PASSWORD_TOO_LONG");
        String multi = "ệ".repeat(30); // 30 ký tự, 90 byte
        assertThat(violations(new ChangePasswordRequest("Old", multi, multi))).containsEntry("newPassword",
                "PASSWORD_TOO_LONG");
        assertThat(violations(new ChangePasswordRequest("Old", "abcdefg\u0000h", "x"))).containsEntry("newPassword",
                "PASSWORD_INVALID");
    }

    /** CP-27: toString không in mật khẩu. */
    @Test
    void toStringHidesPasswords() {
        assertThat(new ChangePasswordRequest("SecretOld1", "SecretNew2", "SecretNew2").toString())
                .doesNotContain("SecretOld1").doesNotContain("SecretNew2");
    }

    /** CP-19: JSON chặt: trường lạ như userId bị từ chối. */
    @Test
    void unknownFieldsAreRejectedByStrictJson() {
        ObjectMapper strict = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> strict.readValue(
                "{\"currentPassword\":\"a\",\"newPassword\":\"b\",\"confirmNewPassword\":\"b\",\"userId\":\"x\"}",
                ChangePasswordRequest.class)).isInstanceOf(JsonMappingException.class);
    }
}
