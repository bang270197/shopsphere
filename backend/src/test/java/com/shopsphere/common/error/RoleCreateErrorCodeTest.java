package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Mã lỗi mới của ticket 0044 (ADR 0030 điểm 2): {@code ROLE_CODE_ALREADY_EXISTS} (409). Ánh xạ XC-15..17. */
class RoleCreateErrorCodeTest {

    /** 409, mã chuỗi trùng tên enum, thông điệp tiếng Việt không chứa giá trị người dùng, tra cứu được. */
    @Test
    void roleCodeAlreadyExistsHasContractStatus() {
        ErrorCode code = ErrorCode.ROLE_CODE_ALREADY_EXISTS;

        assertThat(code.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code.getCode()).isEqualTo("ROLE_CODE_ALREADY_EXISTS").isEqualTo(code.name());
        assertThat(code.getMessage()).isNotBlank().matches("(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*");
        assertThat(ErrorCode.fromCode("ROLE_CODE_ALREADY_EXISTS")).contains(code);
    }

    /** Lỗi 409 mặc định của framework (mã 409 đầu tiên) không bị mã mới chen trước. */
    @Test
    void firstConflictCodeIsUnchanged() {
        assertThat(java.util.Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.CONFLICT)
                .findFirst()).contains(ErrorCode.USERNAME_ALREADY_EXISTS);
    }
}
