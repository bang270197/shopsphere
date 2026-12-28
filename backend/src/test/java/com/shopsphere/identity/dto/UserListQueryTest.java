package com.shopsphere.identity.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.UserStatus;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Đơn vị cho {@link UserListQuery} (ticket 0038): mặc định, giới hạn page/size, chuẩn hóa keyword. Ánh xạ UL-06..08, UL-27. */
class UserListQueryTest {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private static Map<String, String> violations(UserListQuery query) {
        return VALIDATOR.validate(query).stream().collect(Collectors.toMap(v -> v.getPropertyPath().toString(),
                ConstraintViolation::getMessage, (a, b) -> a));
    }

    /** UL-06: không truyền gì thì page = 0, size = 20, không bộ lọc. */
    @Test
    void defaultsApplyWhenAbsent() {
        UserListQuery q = new UserListQuery(null, null, null, null, null);

        assertThat(q.page()).isZero();
        assertThat(q.size()).isEqualTo(20);
        assertThat(q.keyword()).isNull();
        assertThat(q.status()).isNull();
        assertThat(q.role()).isNull();
        assertThat(violations(q)).isEmpty();
    }

    /** Biên hợp lệ: page 0 và lớn, size 1 và 100. */
    @Test
    void boundariesAreValid() {
        assertThat(violations(new UserListQuery(0, 1, null, null, null))).isEmpty();
        assertThat(violations(new UserListQuery(Integer.MAX_VALUE, 100, null, null, null))).isEmpty();
    }

    /** UL-07: page âm → VALIDATION_ERROR ở trường page. */
    @Test
    void negativePageIsInvalid() {
        assertThat(violations(new UserListQuery(-1, 20, null, null, null))).containsEntry("page", "VALIDATION_ERROR");
    }

    /** UL-08: size 0, âm, 101 → VALIDATION_ERROR ở trường size. */
    @ParameterizedTest
    @ValueSource(ints = {0, -5, 101, 1000})
    void sizeOutOfRangeIsInvalid(int size) {
        assertThat(violations(new UserListQuery(0, size, null, null, null))).containsEntry("size", "VALIDATION_ERROR");
    }

    /** UL-27: keyword được cắt khoảng trắng hai đầu (kể cả Unicode); rỗng sau khi cắt coi như không có. */
    @Test
    void keywordIsStrippedAndBlankBecomesNull() {
        assertThat(new UserListQuery(null, null, "  customer01 ", null, null).keyword()).isEqualTo("customer01");
        assertThat(new UserListQuery(null, null, "　x　", null, null).keyword()).isEqualTo("x");
        assertThat(new UserListQuery(null, null, "   ", null, null).keyword()).isNull();
        assertThat(new UserListQuery(null, null, "", null, null).keyword()).isNull();
    }

    /** Bộ lọc giữ nguyên enum đã bind. */
    @Test
    void filtersAreKept() {
        UserListQuery q = new UserListQuery(1, 5, "a", UserStatus.LOCKED, SystemRole.STAFF);

        assertThat(q.status()).isEqualTo(UserStatus.LOCKED);
        assertThat(q.role()).isEqualTo(SystemRole.STAFF);
    }

    /** Keyword chứa NUL (Postgres không lưu được) → VALIDATION_ERROR thay vì 500. */
    @Test
    void keywordWithNulIsInvalid() {
        assertThat(violations(new UserListQuery(null, null, "a\u0000b", null, null))).containsEntry("keyword", "VALIDATION_ERROR");
        assertThat(violations(new UserListQuery(null, null, "a%b_c\\d'\"", null, null))).isEmpty();
    }

    /** UL-35: keyword dài đúng 100 ký tự hợp lệ, 101 thì VALIDATION_ERROR; đếm sau khi trim. */
    @Test
    void keywordLengthCapIs100AfterTrim() {
        String k100 = "a".repeat(100);
        String k101 = "a".repeat(101);

        assertThat(violations(new UserListQuery(null, null, k100, null, null))).isEmpty();
        assertThat(violations(new UserListQuery(null, null, k101, null, null))).containsEntry("keyword", "VALIDATION_ERROR");
        // 100 ký tự + khoảng trắng bao quanh: sau trim còn 100 → hợp lệ
        assertThat(violations(new UserListQuery(null, null, "  " + k100 + "  ", null, null))).isEmpty();
        // 101 ký tự + khoảng trắng: sau trim vẫn 101 → lỗi
        assertThat(violations(new UserListQuery(null, null, "  " + k101 + "  ", null, null)))
                .containsEntry("keyword", "VALIDATION_ERROR");
        // đếm theo ký tự (code point), không theo đơn vị UTF-16
        assertThat(violations(new UserListQuery(null, null, "\uD83D\uDE00".repeat(100), null, null))).isEmpty();
    }
}
