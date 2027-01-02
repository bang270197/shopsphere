package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Mã lỗi của ticket 0045 (ADR 0031 điểm 2, 11). Ánh xạ XRU-06, 07, 19, 27. */
class RoleUpdateErrorCodeTest {

    /** Ba mã mới đúng status, mã chuỗi trùng tên enum, thông điệp tiếng Việt, tra cứu được. */
    @Test
    void newCodesHaveContractStatus() {
        assertThat(ErrorCode.ROLE_NOT_FOUND.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(ErrorCode.ROLE_UPDATE_CONFLICT.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        for (ErrorCode c : new ErrorCode[] {ErrorCode.ROLE_NOT_FOUND, ErrorCode.SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED,
                ErrorCode.ROLE_UPDATE_CONFLICT}) {
            assertThat(c.getCode()).isEqualTo(c.name());
            assertThat(c.getMessage()).matches("(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*");
            assertThat(ErrorCode.fromCode(c.getCode())).contains(c);
        }
    }

    /** XRU-27: INVALID_UUID có thông điệp trung tính (dùng chung user và role), mã và status không đổi. */
    @Test
    void invalidUuidMessageIsNeutral() {
        assertThat(ErrorCode.INVALID_UUID.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(ErrorCode.INVALID_UUID.getMessage()).isEqualTo("Mã định danh không đúng định dạng UUID")
                .doesNotContain("người dùng");
    }

    /** Mã 403/404/409 mặc định của framework không bị mã mới chen trước. */
    @Test
    void framewordDefaultsAreUnchanged() {
        assertThat(java.util.Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.CONFLICT).findFirst())
                .contains(ErrorCode.USERNAME_ALREADY_EXISTS);
        assertThat(java.util.Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == HttpStatus.FORBIDDEN).findFirst())
                .contains(ErrorCode.FORBIDDEN);
    }
}
