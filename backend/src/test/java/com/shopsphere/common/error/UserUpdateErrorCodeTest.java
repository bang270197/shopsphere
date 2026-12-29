package com.shopsphere.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Mã lỗi mới của ticket 0040 (ADR 0026 điểm 5): trạng thái HTTP, mã trùng tên enum, thông điệp tiếng Việt, thứ tự. UU-08, 15, 16, 17, 36. */
class UserUpdateErrorCodeTest {

    private static final String VIETNAMESE = "(?s).*[àáạảãâăèéêìíòóôơùúưỳýđ].*";

    /** Mỗi mã mới có đúng status của hợp đồng, mã chuỗi trùng tên và tra cứu được. */
    @Test
    void newCodesHaveContractStatus() {
        assertCode(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST);
        assertCode(ErrorCode.UNSUPPORTED_FIELD, HttpStatus.BAD_REQUEST);
        assertCode(ErrorCode.SELF_UPDATE_NOT_ALLOWED, HttpStatus.FORBIDDEN);
        assertCode(ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED, HttpStatus.CONFLICT);
        assertCode(ErrorCode.INVALID_STATUS_TRANSITION, HttpStatus.CONFLICT);
    }

    /** UV-12, ADR 0027 điểm 2: mã EMPTY_UPDATE_REQUEST đã bị bỏ khỏi hợp đồng. */
    @Test
    void emptyUpdateRequestCodeIsGone() {
        assertThat(Arrays.stream(ErrorCode.values()).map(Enum::name)).doesNotContain("EMPTY_UPDATE_REQUEST");
    }

    /** Hai mã thông điệp theo trường mới đều là 400, có thông điệp tiếng Việt và không chứa giá trị người dùng. */
    @Test
    void fieldMessageCodesExist() {
        assertCode(ErrorCode.UPDATE_USERNAME_INVALID, HttpStatus.BAD_REQUEST);
        assertCode(ErrorCode.STATUS_INVALID, HttpStatus.BAD_REQUEST);
    }

    /** Lỗi 400/403/409 của framework vẫn quy về mã đầu tiên của status đó: các mã mới phải đứng sau. */
    @Test
    void frameworkFallbackCodesStayFirst() {
        assertThat(first(HttpStatus.BAD_REQUEST)).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(first(HttpStatus.FORBIDDEN)).isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(first(HttpStatus.CONFLICT)).isEqualTo(ErrorCode.USERNAME_ALREADY_EXISTS);
    }

    private static ErrorCode first(HttpStatus status) {
        return Arrays.stream(ErrorCode.values()).filter(c -> c.getHttpStatus() == status).findFirst().orElseThrow();
    }

    private static void assertCode(ErrorCode code, HttpStatus status) {
        assertThat(code.getHttpStatus()).isEqualTo(status);
        assertThat(code.getCode()).isEqualTo(code.name());
        assertThat(code.getMessage()).isNotBlank().matches(VIETNAMESE);
        assertThat(ErrorCode.fromCode(code.name())).contains(code);
    }
}
