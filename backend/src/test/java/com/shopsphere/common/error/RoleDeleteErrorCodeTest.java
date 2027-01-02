package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Mã lỗi của ticket 0046 (ADR 0032 điểm 2). Ánh xạ XRD-08, 10, 11, 22. */
class RoleDeleteErrorCodeTest {

    /** Ba mã mới đúng status, mã chuỗi trùng tên enum, thông điệp tiếng Việt, tra cứu được. */
    @Test
    void newCodesHaveContractStatus() {
        assertThat(ErrorCode.SYSTEM_ROLE_DELETION_NOT_ALLOWED.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(ErrorCode.ROLE_IN_USE.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.ROLE_DELETE_CONFLICT.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        for (ErrorCode c : new ErrorCode[] {ErrorCode.SYSTEM_ROLE_DELETION_NOT_ALLOWED, ErrorCode.ROLE_IN_USE,
                ErrorCode.ROLE_DELETE_CONFLICT}) {
            assertThat(c.getCode()).isEqualTo(c.name());
            assertThat(c.getMessage()).matches("(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*");
            assertThat(ErrorCode.fromCode(c.getCode())).contains(c);
        }
    }

    /** Thông điệp không echo id hay mã vai trò, và ba mã phân biệt được với nhau và với mã sửa vai trò. */
    @Test
    void messagesAreDistinctAndNeutral() {
        assertThat(ErrorCode.ROLE_IN_USE.getMessage()).isNotEqualTo(ErrorCode.ROLE_DELETE_CONFLICT.getMessage());
        assertThat(ErrorCode.SYSTEM_ROLE_DELETION_NOT_ALLOWED.getMessage())
                .isNotEqualTo(ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED.getMessage());
        assertThat(ErrorCode.ROLE_DELETE_CONFLICT.getMessage()).isNotEqualTo(ErrorCode.ROLE_UPDATE_CONFLICT.getMessage());
        for (ErrorCode c : new ErrorCode[] {ErrorCode.SYSTEM_ROLE_DELETION_NOT_ALLOWED, ErrorCode.ROLE_IN_USE,
                ErrorCode.ROLE_DELETE_CONFLICT}) {
            assertThat(c.getMessage()).doesNotContain("{").doesNotContain("%");
        }
    }
}
