package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Mã lỗi mới của ticket 0033 (ADR 0021 điểm 4): {@code ACCOUNT_NOT_ACTIVE}. Ánh xạ ME-09..11, ME-23. */
class AccountNotActiveErrorCodeTest {

    /** Là 403, mã chuỗi trùng tên enum, thông điệp tiếng Việt không rỗng và không lộ chi tiết nội bộ. */
    @Test
    void is403WithVietnameseMessage() {
        ErrorCode code = ErrorCode.ACCOUNT_NOT_ACTIVE;

        assertThat(code.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(code.getCode()).isEqualTo("ACCOUNT_NOT_ACTIVE").isEqualTo(code.name());
        assertThat(code.getMessage()).isNotBlank().matches("(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*");
        assertThat(code.getMessage().toLowerCase()).doesNotContain("locked", "disabled", "deleted", "xóa", "khóa");
        assertThat(ErrorCode.fromCode("ACCOUNT_NOT_ACTIVE")).contains(code);
    }

    /** Lỗi 403 của framework vẫn quy về {@code FORBIDDEN}: mã mới phải đứng sau nó. */
    @Test
    void forbiddenStaysFirst403Code() {
        assertThat(Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.FORBIDDEN).findFirst())
                .contains(ErrorCode.FORBIDDEN);
    }
}
