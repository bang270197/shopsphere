package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Mã lỗi CAPTCHA của Login v2.0 (ticket 0035, ADR 0023 điểm 5): hai mã, đều 400, thông điệp tiếng Việt không lộ lý do. */
class CaptchaErrorCodeTest {

    /** Hai mã mới đều 400, mã chuỗi trùng tên enum, tra ngược được. */
    @Test
    void bothCodesAreBadRequest() {
        for (ErrorCode code : new ErrorCode[] {ErrorCode.CAPTCHA_REQUIRED, ErrorCode.CAPTCHA_INVALID}) {
            assertThat(code.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(code.getCode()).isEqualTo(code.name());
            assertThat(code.getMessage()).isNotBlank();
            assertThat(ErrorCode.fromCode(code.name())).contains(code);
        }
    }

    /** CAPTCHA_INVALID gộp một thông điệp, không nêu lý do (hết hạn/đã dùng/sai) để bot không phân biệt. */
    @Test
    void invalidMessageDoesNotRevealTheReason() {
        assertThat(ErrorCode.CAPTCHA_INVALID.getMessage()).isEqualTo("CAPTCHA không đúng hoặc đã hết hạn");
    }

    /** Mã 400 đầu tiên vẫn là VALIDATION_ERROR (lỗi framework 400 phải quy về nó). */
    @Test
    void validationErrorStaysTheFirstBadRequestCode() {
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.BAD_REQUEST).findFirst())
                .contains(ErrorCode.VALIDATION_ERROR);
    }
}
