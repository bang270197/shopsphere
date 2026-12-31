package com.shopsphere.identity.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Đọc, chuẩn hóa và kiểm body của {@code POST /api/v1/roles} (ticket 0044, ADR 0030 điểm 4, 5). Ánh xạ XC-07..14, 18, 19, 34. */
class CreateRoleRequestTest {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, true)
            .configure(StreamReadFeature.STRICT_DUPLICATE_DETECTION.mappedFeature(), true);

    private static CreateRoleRequest parse(String json) {
        return CreateRoleRequest.parse(json == null ? null : json.getBytes(StandardCharsets.UTF_8), MAPPER);
    }

    private static ApiException failure(String json) {
        return Assertions.assertThrows(ApiException.class, () -> parse(json));
    }

    /** XC-01: ba trường hợp lệ được giữ nguyên (code đã UPPERCASE sẵn). */
    @Test
    void validBodyIsAccepted() {
        CreateRoleRequest r = parse("{\"code\":\"ORDER_MANAGER\",\"name\":\"Order Manager\",\"description\":\"Manage orders\"}");

        assertThat(r.code()).isEqualTo("ORDER_MANAGER");
        assertThat(r.name()).isEqualTo("Order Manager");
        assertThat(r.description()).isEqualTo("Manage orders");
    }

    /** XC-13, 14: code và name được cắt khoảng trắng đầu/cuối, code thành UPPERCASE, name giữ hoa/thường, description được cắt. */
    @Test
    void normalizesCodeNameAndDescription() {
        CreateRoleRequest r = parse("{\"code\":\"  order_manager  \",\"name\":\"  Order Manager  \",\"description\":\"  Mô tả  \"}");

        assertThat(r.code()).isEqualTo("ORDER_MANAGER");
        assertThat(r.name()).isEqualTo("Order Manager");
        assertThat(r.description()).isEqualTo("Mô tả");
    }

    /** XC-12: description vắng, null, rỗng hoặc chỉ khoảng trắng đều thành null; 255 ký tự chấp nhận. */
    @Test
    void descriptionAbsentNullBlankBecomesNull() {
        assertThat(parse("{\"code\":\"ROLE_A1\",\"name\":\"n\"}").description()).isNull();
        assertThat(parse("{\"code\":\"ROLE_A1\",\"name\":\"n\",\"description\":null}").description()).isNull();
        assertThat(parse("{\"code\":\"ROLE_A1\",\"name\":\"n\",\"description\":\"\"}").description()).isNull();
        assertThat(parse("{\"code\":\"ROLE_A1\",\"name\":\"n\",\"description\":\"   \"}").description()).isNull();
        assertThat(parse("{\"code\":\"ROLE_A1\",\"name\":\"n\",\"description\":\"" + "d".repeat(255) + "\"}").description())
                .hasSize(255);
    }

    /** XC-10, 11: biên độ dài code (4 và 50 hợp lệ) và name (1 và 100 hợp lệ). */
    @Test
    void lengthBoundariesAreAccepted() {
        assertThat(parse("{\"code\":\"ABCD\",\"name\":\"n\"}").code()).isEqualTo("ABCD");
        assertThat(parse("{\"code\":\"" + "A".repeat(50) + "\",\"name\":\"" + "n".repeat(100) + "\"}").name()).hasSize(100);
    }

    /** XC-07: không có body, rỗng, chỉ khoảng trắng, JSON hỏng, dữ liệu thừa, khóa trùng, mảng, chuỗi, số, null → INVALID_REQUEST. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "{", "{\"code\":\"ROLE_A1\",\"name\":\"n\"} x", "{\"name\":\"a\",\"name\":\"b\"}", "[]",
            "\"x\"", "123", "null", "{\"code\":\"ROLE_A1\",\"name\":\"n\"}{}"})
    void unreadableOrNonObjectBodyIsInvalidRequest(String json) {
        assertThat(failure(json).getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    /** XC-07: body null (không gửi) là INVALID_REQUEST. */
    @Test
    void nullBodyIsInvalidRequest() {
        assertThat(failure(null).getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    /** XC-08: {@code {}} là VALIDATION_ERROR (khác PATCH /users), details có cả code và name. */
    @Test
    void emptyObjectIsValidationError() {
        ApiException e = failure("{}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).containsOnlyKeys("code", "name");
    }

    /** XC-09: thiếu hoặc null code/name, name toàn khoảng trắng → VALIDATION_ERROR trên đúng trường. */
    @Test
    void missingNullOrBlankRequiredFields() {
        assertThat(failure("{\"name\":\"n\"}").getDetails()).containsOnlyKeys("code");
        assertThat(failure("{\"code\":null,\"name\":\"n\"}").getDetails()).containsOnlyKeys("code");
        assertThat(failure("{\"code\":\"ROLE_A1\"}").getDetails()).containsOnlyKeys("name");
        assertThat(failure("{\"code\":\"ROLE_A1\",\"name\":null}").getDetails()).containsOnlyKeys("name");
        assertThat(failure("{\"code\":\"ROLE_A1\",\"name\":\"   \"}").getDetails()).containsOnlyKeys("name");
        assertThat(failure("{\"code\":\"   \",\"name\":\"n\"}").getDetails()).containsOnlyKeys("code");
    }

    /** XC-10: code sai định dạng (ngắn, dài, dấu, khoảng trắng giữa, ký tự lạ, Unicode kể cả ß/ı biến thành ASCII khi UPPERCASE). */
    @ParameterizedTest
    @ValueSource(strings = {"ORD", "ABCDEFGHIJ1234567890ABCDEFGHIJ1234567890ABCDEFGHIJ1", "ORDER-MANAGER", "ORDER MANAGER",
            "ORDER@X", "ORDER.MGR", "ĐƠN_HÀNG", "ORDERß", "ORDERı1", "ORDER\\tX"})
    void invalidCodeIsValidationError(String code) {
        ApiException e = failure("{\"code\":\"" + code + "\",\"name\":\"n\"}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).containsOnlyKeys("code");
    }

    /** XC-11, 12: name 101 ký tự, description 256 ký tự → VALIDATION_ERROR. */
    @Test
    void tooLongNameOrDescription() {
        assertThat(failure("{\"code\":\"ROLE_A1\",\"name\":\"" + "n".repeat(101) + "\"}").getDetails()).containsOnlyKeys("name");
        assertThat(failure("{\"code\":\"ROLE_A1\",\"name\":\"n\",\"description\":\"" + "d".repeat(256) + "\"}").getDetails())
                .containsOnlyKeys("description");
    }

    /** XC-34: kiểu sai (số, mảng, object, boolean) → VALIDATION_ERROR, không ép kiểu. */
    @Test
    void wrongTypesAreNotCoerced() {
        ApiException e = failure("{\"code\":123,\"name\":[\"x\"],\"description\":{}}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(e.getDetails()).containsOnlyKeys("code", "name", "description");
        assertThat(failure("{\"code\":true,\"name\":1.5}").getDetails()).containsOnlyKeys("code", "name");
    }

    /** XC-18, 19: trường lạ (kể cả isSystem, isAssignable, permissions, id, createdAt, updatedAt, deletedAt) → UNSUPPORTED_FIELD, đến trước lỗi giá trị. */
    @ParameterizedTest
    @ValueSource(strings = {"isSystem", "isAssignable", "permissions", "id", "createdAt", "updatedAt", "deletedAt", "Code", "x"})
    void unsupportedFieldIsRejected(String field) {
        ApiException e = failure("{\"code\":\"ROLE_A1\",\"name\":\"n\",\"" + field + "\":true}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNSUPPORTED_FIELD);
        assertThat(e.getDetails()).containsOnlyKeys(field);
    }

    /** UNSUPPORTED_FIELD thắng VALIDATION_ERROR; tên khóa kỳ quặc không được nhắc lại. */
    @Test
    void unsupportedFieldBeatsValidationAndOddNamesAreNotEchoed() {
        ApiException e = failure("{\"code\":1,\"isSystem\":true,\"<script>\":1}");

        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNSUPPORTED_FIELD);
        assertThat(e.getDetails()).containsOnlyKeys("isSystem");
    }

    /** details không chứa giá trị người dùng đã gửi. */
    @Test
    void detailsDoNotEchoValues() {
        ApiException e = failure("{\"code\":\"SECRET-VALUE\",\"name\":\"n\"}");

        assertThat(((Map<?, ?>) e.getDetails()).values()).noneMatch(v -> v.toString().contains("SECRET"));
    }

    /** XC-36: NUL (đầu, giữa, cuối) và ký tự điều khiển C0/DEL trong name hoặc description → VALIDATION_ERROR đúng trường, không echo; tab, xuống dòng, CR được giữ. */
    @ParameterizedTest
    @ValueSource(strings = {"\\u0000abc", "ab\\u0000cd", "abc\\u0000", "\\u0000", "ab\\u0001cd", "ab\\u001fcd", "ab\\u007fcd"})
    void controlCharactersInNameOrDescriptionAreValidationErrors(String escaped) {
        ApiException name = failure("{\"code\":\"ROLE_A1\",\"name\":\"" + escaped + "\"}");
        assertThat(name.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(name.getDetails()).containsOnlyKeys("name");
        ApiException desc = failure("{\"code\":\"ROLE_A1\",\"name\":\"n\",\"description\":\"" + escaped + "\"}");
        assertThat(desc.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(desc.getDetails()).containsOnlyKeys("description");
        assertThat(desc.getDetails().values()).noneMatch(v -> v.contains("abc"));
    }

    /** XC-36: tab, xuống dòng và CR (hợp lệ trong văn bản) vẫn được chấp nhận ở giữa chuỗi. */
    @Test
    void tabAndNewlinesAreAllowedInside() {
        CreateRoleRequest r = parse("{\"code\":\"ROLE_A1\",\"name\":\"a\\tb\",\"description\":\"x\\ny\\r\\nz\"}");

        assertThat(r.name()).isEqualTo("a\tb");
        assertThat(r.description()).isEqualTo("x\ny\r\nz");
    }

    /** toString không in giá trị. */
    @Test
    void toStringHasNoValues() {
        assertThat(parse("{\"code\":\"ROLE_A1\",\"name\":\"Tên bí mật\",\"description\":\"bí mật\"}").toString())
                .doesNotContain("ROLE_A1").doesNotContain("bí mật");
    }
}
