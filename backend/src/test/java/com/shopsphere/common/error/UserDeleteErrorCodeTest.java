package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Mã lỗi mới của ticket 0042 (ADR 0028): {@code SELF_DELETE_NOT_ALLOWED} (403), thông điệp tiếng Việt, không chen trước mã 403 mặc định. XD-05, XD-18. */
class UserDeleteErrorCodeTest {

    private static final String VIETNAMESE = "(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*";

    /** SELF_DELETE_NOT_ALLOWED là 403, mã chuỗi trùng tên enum, thông điệp tiếng Việt không lộ giá trị người dùng, tra cứu được. */
    @Test
    void selfDeleteNotAllowedHasContractStatus() {
        ErrorCode code = ErrorCode.SELF_DELETE_NOT_ALLOWED;

        assertThat(code.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(code.getCode()).isEqualTo("SELF_DELETE_NOT_ALLOWED").isEqualTo(code.name());
        assertThat(code.getMessage()).isNotBlank().matches(VIETNAMESE);
        assertThat(ErrorCode.fromCode("SELF_DELETE_NOT_ALLOWED")).contains(code);
    }

    /** Lỗi 403 của framework vẫn quy về FORBIDDEN (mã 403 đầu tiên); mã mới đứng sau và khác SELF_UPDATE_NOT_ALLOWED. */
    @Test
    void frameworkForbiddenFallbackStaysFirst() {
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.FORBIDDEN).findFirst())
                .contains(ErrorCode.FORBIDDEN);
        assertThat(ErrorCode.SELF_DELETE_NOT_ALLOWED.getMessage()).isNotEqualTo(ErrorCode.SELF_UPDATE_NOT_ALLOWED.getMessage());
    }
}
