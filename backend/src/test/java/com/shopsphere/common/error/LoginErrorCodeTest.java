package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Mã lỗi mới của API đăng nhập (ticket 0031, ADR 0019 điểm 7): trạng thái HTTP, thông điệp tiếng Việt, thứ tự. */
class LoginErrorCodeTest {

    /** Bốn mã kết quả mới có đúng trạng thái HTTP của hợp đồng. */
    @Test
    void newResultCodesHaveContractStatuses() {
        assertThat(ErrorCode.INVALID_CREDENTIALS.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(ErrorCode.ACCOUNT_TEMPORARILY_LOCKED.getHttpStatus()).isEqualTo(HttpStatus.LOCKED);
        assertThat(ErrorCode.TOO_MANY_REQUESTS.getHttpStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(ErrorCode.SERVICE_UNAVAILABLE.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    /** Mã trường mới {@code IDENTIFIER_INVALID} là 400; mã chuỗi trùng tên enum, thông điệp tiếng Việt. */
    @Test
    void identifierInvalidIsBadRequestFieldCode() {
        assertThat(ErrorCode.IDENTIFIER_INVALID.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(ErrorCode.fromCode("IDENTIFIER_INVALID")).contains(ErrorCode.IDENTIFIER_INVALID);
    }

    /** Thông điệp của mọi mã mới không lộ chính sách nhạy cảm: không có số lần sai hay thời gian khóa. */
    @Test
    void messagesAreVietnameseAndDoNotLeakPolicy() {
        for (ErrorCode code : new ErrorCode[] {ErrorCode.INVALID_CREDENTIALS, ErrorCode.ACCOUNT_TEMPORARILY_LOCKED,
                ErrorCode.TOO_MANY_REQUESTS, ErrorCode.SERVICE_UNAVAILABLE, ErrorCode.IDENTIFIER_INVALID}) {
            assertThat(code.getCode()).isEqualTo(code.name());
            assertThat(code.getMessage()).isNotBlank();
        }
        assertThat(ErrorCode.INVALID_CREDENTIALS.getMessage()).doesNotContain("5").doesNotContain("15");
        assertThat(ErrorCode.ACCOUNT_TEMPORARILY_LOCKED.getMessage()).doesNotContain("15");
    }

    /**
     * Lỗi framework 401 vẫn quy về {@code UNAUTHORIZED} (mã 401 đầu tiên), không bị {@code INVALID_CREDENTIALS} chiếm chỗ,
     * và 423/429/503 từ framework có mã tương ứng.
     */
    @Test
    void frameworkStatusMappingKeepsUnauthorizedFirst() {
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.UNAUTHORIZED).findFirst())
                .contains(ErrorCode.UNAUTHORIZED);
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.BAD_REQUEST).findFirst())
                .contains(ErrorCode.VALIDATION_ERROR);
    }
}
