package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Hai mã lỗi mới của ticket 0039 (ADR 0025 điểm 1): trạng thái, thông điệp tiếng Việt, thứ tự. Ánh xạ UD-09, UD-10. */
class UserDetailErrorCodeTest {

    /** {@code INVALID_UUID} là 400, mã trùng tên enum, thông điệp tiếng Việt, không chứa giá trị người dùng. */
    @Test
    void invalidUuidIs400() {
        ErrorCode code = ErrorCode.INVALID_UUID;

        assertThat(code.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(code.getCode()).isEqualTo("INVALID_UUID").isEqualTo(code.name());
        assertThat(code.getMessage()).isNotBlank().matches("(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*");
        assertThat(ErrorCode.fromCode("INVALID_UUID")).contains(code);
    }

    /** {@code USER_NOT_FOUND} là 404, mã trùng tên enum, thông điệp tiếng Việt. */
    @Test
    void userNotFoundIs404() {
        ErrorCode code = ErrorCode.USER_NOT_FOUND;

        assertThat(code.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(code.getCode()).isEqualTo("USER_NOT_FOUND").isEqualTo(code.name());
        assertThat(code.getMessage()).isNotBlank().matches("(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*");
        assertThat(ErrorCode.fromCode("USER_NOT_FOUND")).contains(code);
    }

    /** Lỗi 400 và 404 của framework vẫn quy về mã đầu tiên của chúng: hai mã mới phải đứng sau. */
    @Test
    void frameworkFallbackCodesStayFirst() {
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.BAD_REQUEST).findFirst())
                .contains(ErrorCode.VALIDATION_ERROR);
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.NOT_FOUND).findFirst())
                .contains(ErrorCode.NOT_FOUND);
    }
}
