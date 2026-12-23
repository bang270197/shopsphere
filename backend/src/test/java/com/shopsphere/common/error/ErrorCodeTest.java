package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * Kiểm tra enum {@link ErrorCode}: đủ 10 mã tối thiểu của ADR 0015 với {@code httpStatus} đúng, mã chuỗi trùng tên enum,
 * thông điệp tiếng Việt, và các tên cũ đã bị đổi.
 */
class ErrorCodeTest {

    /** Ký tự có dấu tiếng Việt, dùng để kiểm thông điệp là tiếng Việt chứ không phải tiếng Anh. */
    private static final Pattern VIETNAMESE = Pattern.compile(
            ".*[àáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđ].*", Pattern.CASE_INSENSITIVE);

    /** TC-05: đủ 10 mã tối thiểu và đúng trạng thái HTTP của từng mã. */
    @Test
    void hasTheTenMinimumCodesWithExpectedHttpStatus() {
        Map<String, HttpStatus> expected = new LinkedHashMap<>();
        expected.put("VALIDATION_ERROR", HttpStatus.BAD_REQUEST);
        expected.put("PASSWORD_MISMATCH", HttpStatus.BAD_REQUEST);
        expected.put("USERNAME_ALREADY_EXISTS", HttpStatus.CONFLICT);
        expected.put("EMAIL_ALREADY_EXISTS", HttpStatus.CONFLICT);
        expected.put("INTERNAL_SERVER_ERROR", HttpStatus.INTERNAL_SERVER_ERROR);
        expected.put("UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
        expected.put("FORBIDDEN", HttpStatus.FORBIDDEN);
        expected.put("NOT_FOUND", HttpStatus.NOT_FOUND);
        expected.put("METHOD_NOT_ALLOWED", HttpStatus.METHOD_NOT_ALLOWED);
        expected.put("UNSUPPORTED_MEDIA_TYPE", HttpStatus.UNSUPPORTED_MEDIA_TYPE);

        expected.forEach((name, status) ->
                assertThat(ErrorCode.valueOf(name).getHttpStatus()).as(name).isEqualTo(status));
    }

    /** Ticket 0028: các mã thông điệp theo trường (message của constraint) tồn tại, đều 400 và có thông điệp tiếng Việt. */
    @Test
    void hasFieldMessageCodesForRegistration() {
        for (String name : new String[] {"FIELD_REQUIRED", "USERNAME_INVALID", "USERNAME_RESERVED", "EMAIL_INVALID",
                "PASSWORD_TOO_SHORT", "PASSWORD_TOO_LONG", "FULL_NAME_INVALID", "PASSWORD_INVALID", "PHONE_INVALID"}) {
            assertThat(ErrorCode.valueOf(name).getHttpStatus()).as(name).isEqualTo(HttpStatus.BAD_REQUEST);
        }
    }

    /** Lỗi framework 400 không có mã riêng phải quy về {@code VALIDATION_ERROR}: nó phải là mã 400 đầu tiên trong enum. */
    @Test
    void validationErrorIsTheFirstBadRequestCode() {
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.BAD_REQUEST).findFirst())
                .contains(ErrorCode.VALIDATION_ERROR);
    }

    /** TC-05: mã chuỗi trùng tên enum, thông điệp không rỗng và bằng tiếng Việt. */
    @Test
    void codeEqualsNameAndMessageIsVietnamese() {
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(code.getCode()).as(code.name()).isEqualTo(code.name());
            assertThat(code.getMessage()).as(code.name()).isNotBlank().matches(VIETNAMESE);
        }
    }

    /** TC-05: tên cũ của skeleton không còn tồn tại. */
    @Test
    void oldNamesAreGone() {
        assertThat(Arrays.stream(ErrorCode.values()).map(ErrorCode::name))
                .doesNotContain("VALIDATION_FAILED", "INTERNAL_ERROR");
    }

    /** Tra cứu theo mã chuỗi (dùng để đổi message của constraint thành thông điệp thật). */
    @Test
    void fromCodeFindsKnownCodesOnly() {
        assertThat(ErrorCode.fromCode("FORBIDDEN")).contains(ErrorCode.FORBIDDEN);
        assertThat(ErrorCode.fromCode("nope")).isEmpty();
        assertThat(ErrorCode.fromCode(null)).isEmpty();
    }

    /** {@link ApiException} nhận {@link ErrorCode}, lấy status và thông điệp từ đó, details mặc định rỗng và bất biến. */
    @Test
    void apiExceptionCarriesErrorCodeAndDefaultsDetailsToEmpty() {
        ApiException ex = new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
        assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS);
        assertThat(ex.getMessage()).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS.getMessage());
        assertThat(ex.getDetails()).isEmpty();

        ApiException withDetails = new ApiException(ErrorCode.VALIDATION_ERROR, Map.of("name", "x"));
        assertThat(withDetails.getDetails()).containsEntry("name", "x");
    }
}
