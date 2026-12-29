package com.shopsphere.identity.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.UserStatus;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Đọc và validate body của {@code PATCH /users/{id}} (ticket 0040, ADR 0026 điểm 7, 8). Ánh xạ UU-12..22, 52. */
class UpdateUserRequestTest {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, true)
            .configure(StreamReadFeature.STRICT_DUPLICATE_DETECTION.mappedFeature(), true);

    private static UpdateUserRequest parse(String json) {
        return UpdateUserRequest.parse(json == null ? null : json.getBytes(StandardCharsets.UTF_8), MAPPER);
    }

    private static ApiException failure(String json) {
        return org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, () -> parse(json));
    }

    /** UU-12: chỉ một trường thì các trường khác vắng (null trong bản ghi) và được giữ nguyên. */
    @Test
    void onlyEmailLeavesOthersAbsent() {
        UpdateUserRequest r = parse("{\"email\":\"new@example.com\"}");

        assertThat(r.email()).isEqualTo("new@example.com");
        assertThat(r.username()).isNull();
        assertThat(r.status()).isNull();
    }

    /** UU-03: đủ ba trường, status đúng chữ hoa. */
    @Test
    void allThreeFields() {
        UpdateUserRequest r = parse("{\"username\":\"customer01_new\",\"email\":\"a@b.com\",\"status\":\"LOCKED\"}");

        assertThat(r.username()).isEqualTo("customer01_new");
        assertThat(r.email()).isEqualTo("a@b.com");
        assertThat(r.status()).isEqualTo(UserStatus.LOCKED);
    }

    /** UU-19: trim đầu/cuối cho username và email; biên 4 và 50 ký tự; có dấu gạch dưới và dấu chấm. */
    @Test
    void trimsAndAcceptsBoundaries() {
        assertThat(parse("{\"username\":\"  ab_.  \"}").username()).isEqualTo("ab_.");
        assertThat(parse("{\"username\":\"" + "a".repeat(50) + "\"}").username()).hasSize(50);
        assertThat(parse("{\"username\":\"_a.b\"}").username()).isEqualTo("_a.b");
        assertThat(parse("{\"email\":\"  x@example.com \"}").email()).isEqualTo("x@example.com");
    }

    /** UU-20: email 255 ký tự hợp lệ, 256 thì không. */
    @Test
    void emailLengthBoundary() {
        String ok = "a".repeat(255 - "@example.com".length()) + "@example.com";
        assertThat(ok).hasSize(255);
        assertThat(parse("{\"email\":\"" + ok + "\"}").email()).isEqualTo(ok);

        ApiException e = failure("{\"email\":\"a" + ok + "\"}");
        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).containsOnlyKeys("email");
    }

    /** UU-19: username 50 ký tự có trim: khoảng trắng hai đầu không tính vào độ dài. */
    @Test
    void lengthIsCountedAfterTrim() {
        assertThat(parse("{\"username\":\" " + "b".repeat(50) + " \"}").username()).hasSize(50);
        assertThat(failure("{\"username\":\" abc \"}").getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    /** UU-13: null cho mọi trường → VALIDATION_ERROR nêu đúng trường. */
    @ParameterizedTest
    @ValueSource(strings = {"username", "email", "status"})
    void nullIsRejected(String field) {
        ApiException e = failure("{\"" + field + "\":null}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).containsOnlyKeys(field);
    }

    /** UU-14: chuỗi rỗng hoặc toàn khoảng trắng → VALIDATION_ERROR. */
    @ParameterizedTest
    @ValueSource(strings = {"{\"email\":\"\"}", "{\"email\":\"   \"}", "{\"username\":\"\"}", "{\"username\":\"  \"}",
            "{\"status\":\"\"}", "{\"status\":\" \"}"})
    void blankIsRejected(String json) {
        assertThat(failure(json).getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    /** UV-10, UV-11: body vắng, rỗng, chỉ khoảng trắng hoặc {@code {}} → INVALID_REQUEST (ADR 0027 điểm 2). */
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "{}", " { } "})
    void emptyBodyIsRejected(String json) {
        assertThat(failure(json).getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    /** UV-11: không có body (null). */
    @Test
    void nullBodyIsEmptyUpdate() {
        assertThat(failure(null).getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    /** UU-16: mảng, JSON hỏng, giá trị rời, dữ liệu thừa, khóa trùng → INVALID_REQUEST. */
    @ParameterizedTest
    @ValueSource(strings = {"[]", "[{\"email\":\"a@b.com\"}]", "{\"email\":", "not json", "\"text\"", "123", "null",
            "{\"email\":\"a@b.com\"} extra", "{\"email\":\"a@b.com\",\"email\":\"c@d.com\"}"})
    void malformedOrNonObjectIsInvalidRequest(String json) {
        assertThat(failure(json).getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    /** UU-16: kiểu sai (status là số, username là boolean, email là object) → VALIDATION_ERROR nêu trường. */
    @ParameterizedTest
    @ValueSource(strings = {"{\"status\":1}", "{\"username\":true}", "{\"email\":{\"a\":1}}", "{\"email\":[\"a@b.com\"]}",
            "{\"username\":12345}"})
    void wrongTypeIsValidationError(String json) {
        ApiException e = failure(json);

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).hasSize(1);
    }

    /** UU-17: trường không hỗ trợ (đứng một mình hoặc kèm trường hợp lệ) → UNSUPPORTED_FIELD, trước cả validation giá trị. */
    @ParameterizedTest
    @ValueSource(strings = {"{\"roles\":[\"ADMIN\"]}", "{\"password\":\"x\"}", "{\"id\":\"1\"}", "{\"passwordHash\":\"x\"}",
            "{\"deletedAt\":null}", "{\"version\":1}", "{\"deleted_at\":\"x\"}", "{\"email\":\"a@b.com\",\"roles\":[]}",
            "{\"email\":\"bad\",\"permissions\":[]}", "{\"Email\":\"a@b.com\"}"})
    void unsupportedFieldIsRejected(String json) {
        assertThat(failure(json).getErrorCode()).isEqualTo(ErrorCode.UNSUPPORTED_FIELD);
    }

    /** UU-17: tên trường lạ chỉ được nhắc lại khi an toàn (ký tự đơn giản, ngắn); tên kỳ quặc không bị echo. */
    @Test
    void unsupportedDetailsEchoOnlySafeNames() {
        ApiException safe = failure("{\"roles\":[]}");
        ApiException weird = failure("{\"<script>alert(1)</script>\":1}");

        assertThat(safe.getDetails()).containsOnlyKeys("roles");
        assertThat(weird.getDetails().toString()).doesNotContain("script");
    }

    /** UU-18: username sai độ dài hoặc ký tự (ASCII, khoảng trắng giữa, @, có dấu) → VALIDATION_ERROR nêu `username`, không echo giá trị. */
    @ParameterizedTest
    @ValueSource(strings = {"abc", "a b c d", "a@bcd", "tên_có_dấu", "user-name", "ab\\u0000cd"})
    void invalidUsernameIsRejected(String value) {
        ApiException e = failure("{\"username\":\"" + value + "\"}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).containsOnlyKeys("username");
        assertThat(e.getDetails().toString()).doesNotContain("abc").doesNotContain("user-name");
    }

    /** UU-18: username 51 ký tự. */
    @Test
    void usernameTooLong() {
        assertThat(failure("{\"username\":\"" + "a".repeat(51) + "\"}").getDetails()).containsOnlyKeys("username");
    }

    /** UU-52: ký tự Unicode trông giống ASCII (Cyrillic а, chữ số toàn chiều rộng) bị từ chối. */
    @Test
    void lookAlikeUnicodeIsRejected() {
        assertThat(failure("{\"username\":\"c\\u0430t_01\"}").getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(failure("{\"username\":\"user\\uFF11\\uFF12\"}").getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    /** UU-20: email sai định dạng. */
    @ParameterizedTest
    @ValueSource(strings = {"plainaddress", "a@b", "@example.com", "a b@example.com", "a@@example.com", "a@exa mple.com"})
    void invalidEmailIsRejected(String value) {
        ApiException e = failure("{\"email\":\"" + value + "\"}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).containsOnlyKeys("email");
    }

    /** UU-21: status ngoài danh sách, sai chữ hoa/thường, DELETED → VALIDATION_ERROR nêu `status`. */
    @ParameterizedTest
    @ValueSource(strings = {"FOO", "active", "Active", "DELETED", " ACTIVE", "ACTIVE "})
    void invalidStatusIsRejected(String value) {
        ApiException e = failure("{\"status\":\"" + value + "\"}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).containsOnlyKeys("status");
    }

    /** UU-22: nhiều trường sai cùng lúc được gộp trong một lỗi (mỗi trường một thông điệp). */
    @Test
    void multipleErrorsAreAggregated() {
        ApiException e = failure("{\"username\":\"x\",\"email\":\"bad\",\"status\":\"FOO\"}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).containsOnlyKeys("username", "email", "status");
    }

    /** UU-44: toString không in giá trị (email là dữ liệu cá nhân), chỉ cho biết trường nào có mặt. */
    @Test
    void toStringHidesValues() {
        String text = parse("{\"username\":\"secretname\",\"email\":\"secret@example.com\",\"status\":\"LOCKED\"}")
                .toString();

        assertThat(text).doesNotContain("secretname").doesNotContain("secret@example.com");
    }
}
