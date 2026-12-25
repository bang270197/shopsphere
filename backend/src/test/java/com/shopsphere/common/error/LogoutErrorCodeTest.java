package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Bốn mã lỗi token của API đăng xuất (ticket 0032, ADR 0020 điểm 3): trạng thái, thông điệp tiếng Việt, thứ tự. */
class LogoutErrorCodeTest {

    private static final ErrorCode[] TOKEN_CODES = {ErrorCode.MISSING_ACCESS_TOKEN, ErrorCode.INVALID_ACCESS_TOKEN,
            ErrorCode.ACCESS_TOKEN_EXPIRED, ErrorCode.UNSUPPORTED_TOKEN_TYPE};

    /** Cả bốn mã là 401, mã chuỗi trùng tên enum, thông điệp tiếng Việt không rỗng và khác nhau. */
    @Test
    void tokenCodesAre401WithDistinctVietnameseMessages() {
        for (ErrorCode code : TOKEN_CODES) {
            assertThat(code.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(code.getCode()).isEqualTo(code.name());
            assertThat(code.getMessage()).isNotBlank();
            assertThat(ErrorCode.fromCode(code.name())).contains(code);
        }
        assertThat(Arrays.stream(TOKEN_CODES).map(ErrorCode::getMessage).distinct()).hasSize(4);
    }

    /** Thông điệp không lộ chi tiết nội bộ (thuật toán, secret, tên thư viện, claim). */
    @Test
    void messagesDoNotLeakInternals() {
        for (ErrorCode code : TOKEN_CODES) {
            assertThat(code.getMessage().toLowerCase()).doesNotContain("hs256", "secret", "nimbus", "signature", "claim");
        }
    }

    /** Lỗi 401 của framework vẫn quy về {@code UNAUTHORIZED}: mã mới phải đứng sau nó. */
    @Test
    void unauthorizedStaysFirst401Code() {
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.UNAUTHORIZED).findFirst())
                .contains(ErrorCode.UNAUTHORIZED);
    }
}
