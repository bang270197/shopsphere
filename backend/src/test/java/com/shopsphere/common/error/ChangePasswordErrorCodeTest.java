package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Hai mã lỗi mới của ticket 0034 (ADR 0022 điểm 3): trạng thái, thông điệp tiếng Việt, thứ tự. Ánh xạ CP-05, CP-07, CP-29. */
class ChangePasswordErrorCodeTest {

    /** Sai mật khẩu hiện tại là 401, mã trùng tên enum, thông điệp tiếng Việt không lộ nội bộ. */
    @Test
    void invalidCurrentPasswordIs401() {
        ErrorCode code = ErrorCode.INVALID_CURRENT_PASSWORD;

        assertThat(code.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(code.getCode()).isEqualTo("INVALID_CURRENT_PASSWORD").isEqualTo(code.name());
        assertThat(code.getMessage()).isNotBlank().matches("(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*");
        assertThat(ErrorCode.fromCode("INVALID_CURRENT_PASSWORD")).contains(code);
    }

    /** Mật khẩu mới trùng cũ là 400 với thông điệp tiếng Việt. */
    @Test
    void newPasswordSameAsCurrentIs400() {
        ErrorCode code = ErrorCode.NEW_PASSWORD_SAME_AS_CURRENT;

        assertThat(code.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(code.getCode()).isEqualTo("NEW_PASSWORD_SAME_AS_CURRENT").isEqualTo(code.name());
        assertThat(code.getMessage()).isNotBlank().matches("(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*");
        assertThat(ErrorCode.fromCode("NEW_PASSWORD_SAME_AS_CURRENT")).contains(code);
    }

    /** Lỗi 401 và 400 của framework vẫn quy về mã đầu tiên của chúng: mã mới phải đứng sau. */
    @Test
    void frameworkFallbackCodesStayFirst() {
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.UNAUTHORIZED).findFirst())
                .contains(ErrorCode.UNAUTHORIZED);
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.BAD_REQUEST).findFirst())
                .contains(ErrorCode.VALIDATION_ERROR);
    }
}
