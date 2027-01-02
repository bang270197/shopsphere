package com.shopsphere.identity.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** Đọc, chuẩn hóa và kiểm body của {@code PATCH /api/v1/roles/{id}} (ticket 0045, ADR 0031 điểm 5). Ánh xạ XRU-08..15. */
class UpdateRoleRequestTest {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, true)
            .configure(StreamReadFeature.STRICT_DUPLICATE_DETECTION.mappedFeature(), true);

    private static UpdateRoleRequest parse(String json) {
        return UpdateRoleRequest.parse(json == null ? null : json.getBytes(StandardCharsets.UTF_8), MAPPER);
    }

    private static ApiException failure(String json) {
        return Assertions.assertThrows(ApiException.class, () -> parse(json));
    }

    /** XRU-01, 02: ba trường hợp lệ; chỉ một trường thì các trường khác vắng (name/assignable null, descriptionPresent false). */
    @Test
    void presenceIsTracked() {
        UpdateRoleRequest all = parse("{\"name\":\"A\",\"description\":\"B\",\"isAssignable\":false}");
        assertThat(all.name()).isEqualTo("A");
        assertThat(all.descriptionPresent()).isTrue();
        assertThat(all.description()).isEqualTo("B");
        assertThat(all.assignable()).isFalse();

        UpdateRoleRequest nameOnly = parse("{\"name\":\"A\"}");
        assertThat(nameOnly.descriptionPresent()).isFalse();
        assertThat(nameOnly.assignable()).isNull();
        UpdateRoleRequest assignableOnly = parse("{\"isAssignable\":true}");
        assertThat(assignableOnly.name()).isNull();
        assertThat(assignableOnly.assignable()).isTrue();
        UpdateRoleRequest descOnly = parse("{\"description\":null}");
        assertThat(descOnly.descriptionPresent()).isTrue();
        assertThat(descOnly.description()).isNull();
    }

    /** XRU-15: cắt khoảng trắng đầu/cuối, giữ khoảng trắng giữa và hoa/thường. */
    @Test
    void trimsButKeepsInnerSpaces() {
        UpdateRoleRequest r = parse("{\"name\":\"  Order   Manager \",\"description\":\"  Mô  tả  \"}");
        assertThat(r.name()).isEqualTo("Order   Manager");
        assertThat(r.description()).isEqualTo("Mô  tả");
    }

    /** XRU-11: description null, rỗng, toàn khoảng trắng đều thành null (nhưng vẫn "có mặt"). */
    @Test
    void blankDescriptionBecomesNull() {
        for (String d : List.of("null", "\"\"", "\"   \"", "\"\\t\\n\"")) {
            UpdateRoleRequest r = parse("{\"description\":" + d + "}");
            assertThat(r.descriptionPresent()).as(d).isTrue();
            assertThat(r.description()).as(d).isNull();
        }
    }

    /** XRU-08: body vắng / rỗng / chỉ khoảng trắng / JSON hỏng / không phải object / {} / dữ liệu thừa / khóa trùng → INVALID_REQUEST. */
    @Test
    void unreadableBodyIsInvalidRequest() {
        for (String b : new String[] {null, "", "  ", "{", "[]", "\"x\"", "null", "{}", "{\"name\":\"a\"} x", "{\"name\":\"a\",\"name\":\"b\"}"}) {
            assertThat(failure(b).getErrorCode()).as(String.valueOf(b)).isEqualTo(ErrorCode.INVALID_REQUEST);
        }
    }

    /** XRU-09: trường lạ → UNSUPPORTED_FIELD, đến trước kiểm giá trị; chỉ nhắc tên an toàn. */
    @Test
    void unsupportedFieldsWinOverValueErrors() {
        for (String f : List.of("code", "id", "isSystem", "permissions", "createdAt", "updatedAt", "deletedAt", "version", "foo")) {
            ApiException e = failure("{\"name\":\"\",\"" + f + "\":1}");
            assertThat(e.getErrorCode()).as(f).isEqualTo(ErrorCode.UNSUPPORTED_FIELD);
        }
        ApiException weird = failure("{\"na me<script>\":1}");
        assertThat(weird.getErrorCode()).isEqualTo(ErrorCode.UNSUPPORTED_FIELD);
        assertThat(String.valueOf(weird.getDetails())).doesNotContain("script");
    }

    /** XRU-10: name null / rỗng / khoảng trắng / 101 ký tự / sai kiểu → VALIDATION_ERROR; 100 ký tự hợp lệ. */
    @Test
    void invalidNameIsValidationError() {
        for (String n : List.of("null", "\"\"", "\"   \"", "\"" + "n".repeat(101) + "\"", "1", "[]", "{}", "true")) {
            ApiException e = failure("{\"name\":" + n + "}");
            assertThat(e.getErrorCode()).as(n).isEqualTo(ErrorCode.VALIDATION_ERROR);
            assertThat(e.getDetails()).as(n).containsOnlyKeys("name");
        }
        assertThat(parse("{\"name\":\"" + "n".repeat(100) + "\"}").name()).hasSize(100);
        assertThat(parse("{\"name\":\"  " + "n".repeat(100) + "  \"}").name()).hasSize(100);
    }

    /** XRU-12: description 256 ký tự / sai kiểu → VALIDATION_ERROR; 255 hợp lệ. */
    @Test
    void invalidDescriptionIsValidationError() {
        for (String d : List.of("\"" + "d".repeat(256) + "\"", "1", "[]", "{}", "false")) {
            assertThat(failure("{\"description\":" + d + "}").getErrorCode()).as(d).isEqualTo(ErrorCode.VALIDATION_ERROR);
        }
        assertThat(parse("{\"description\":\"" + "d".repeat(255) + "\"}").description()).hasSize(255);
    }

    /** XRU-13: isAssignable null / chuỗi / số / mảng → VALIDATION_ERROR (không ép kiểu). */
    @Test
    void assignableMustBeRealBoolean() {
        for (String v : List.of("null", "\"true\"", "\"false\"", "1", "0", "[]", "{}")) {
            ApiException e = failure("{\"isAssignable\":" + v + "}");
            assertThat(e.getErrorCode()).as(v).isEqualTo(ErrorCode.VALIDATION_ERROR);
            assertThat(e.getDetails()).as(v).containsOnlyKeys("isAssignable");
        }
    }

    /** XRU-14: NUL/C0/DEL ở đầu/giữa/cuối name và description → VALIDATION_ERROR; tab/LF/CR bên trong hợp lệ; lỗi gộp theo trường. */
    @Test
    void controlCharactersAreRejected() {
        for (String c : List.of("\\u0000", "\\u0001", "\\u001f", "\\u007f", "\\u0008")) {
            for (String field : List.of("name", "description")) {
                // U+001C..U+001F là khoảng trắng theo Java nên bị cắt khi ở đầu/cuối (không bao giờ được lưu); chỉ kiểm ở giữa.
                List<String> positions = c.equals("\\u001f") ? List.of("a" + c + "b") : List.of(c + "ab", "a" + c + "b", "ab" + c);
                for (String v : positions) {
                    ApiException e = failure("{\"" + field + "\":\"" + v + "\"}");
                    assertThat(e.getErrorCode()).as(field + v).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(e.getDetails()).containsOnlyKeys(field);
                }
            }
        }
        UpdateRoleRequest ok = parse("{\"name\":\"a\\tb\",\"description\":\"x\\ny\\rz\"}");
        assertThat(ok.name()).isEqualTo("a\tb");
        assertThat(ok.description()).isEqualTo("x\ny\rz");
        ApiException both = failure("{\"name\":null,\"description\":1,\"isAssignable\":\"x\"}");
        assertThat(both.getDetails()).containsOnlyKeys("name", "description", "isAssignable");
    }

    /** toString không in giá trị. */
    @Test
    void toStringHidesValues() {
        assertThat(parse("{\"name\":\"Secret\",\"description\":\"Hidden\"}").toString()).isEqualTo("UpdateRoleRequest[name, description]")
                .doesNotContain("Secret").doesNotContain("Hidden");
    }
}
