package com.shopsphere.identity.dto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Nội dung đã chuẩn hóa và đã kiểm của {@code POST /api/v1/roles} (ticket 0044, ADR 0030). {@code code} đã cắt khoảng trắng hai
 * đầu và chuyển UPPERCASE, đúng {@code ^[A-Z0-9_]{4,50}$}; {@code name} đã cắt, 1-100 ký tự; {@code description} đã cắt, rỗng
 * thành {@code null}, tối đa 255 ký tự.
 * <p>
 * Không dùng {@code @Valid @RequestBody} vì cần tách trường lạ ({@code UNSUPPORTED_FIELD}) khỏi lỗi giá trị, không ép kiểu và
 * dùng {@code INVALID_REQUEST} cho body vắng/không đọc được; việc đọc JSON thô nằm ở {@link #parse} (cùng mẫu
 * {@code UpdateUserRequest}). {@link #toString()} không in giá trị.
 *
 * @param code        mã vai trò đã chuẩn hóa (UPPERCASE)
 * @param name        tên vai trò đã cắt khoảng trắng
 * @param description mô tả đã cắt khoảng trắng, hoặc {@code null}
 */
public record CreateRoleRequest(String code, String name, String description) {

    private static final String CODE = "code";
    private static final String NAME = "name";
    private static final String DESCRIPTION = "description";

    /** Các trường được hỗ trợ; mọi khóa khác (kể cả {@code isSystem}, {@code permissions}, {@code id}) là {@code UNSUPPORTED_FIELD}. */
    private static final Set<String> SUPPORTED = Set.of(CODE, NAME, DESCRIPTION);

    /** Kiểm trên giá trị gốc (trước khi UPPERCASE) để ký tự Unicode như {@code ß} hay {@code ı} không biến thành ASCII hợp lệ. */
    private static final Pattern CODE_FORMAT = Pattern.compile("[A-Za-z0-9_]{4,50}");

    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_DESCRIPTION_LENGTH = 255;

    /** Tên trường lạ chỉ được nhắc lại khi ngắn và đơn giản (không echo dữ liệu kỳ quặc của client). */
    private static final Pattern SAFE_FIELD_NAME = Pattern.compile("[A-Za-z0-9_]{1,50}");

    private static final int MAX_ECHOED_FIELDS = 10;

    private static final String CONTROL_CHARACTERS = "Không được chứa ký tự điều khiển (kể cả ký tự NUL)";

    private static final String REQUIRED = ErrorCode.FIELD_REQUIRED.getMessage();

    /**
     * Đọc và kiểm toàn bộ body trước khi ghi. Thứ tự: body vắng/rỗng, JSON hỏng, dữ liệu thừa, khóa trùng hoặc không phải object
     * → {@code INVALID_REQUEST}; có trường lạ → {@code UNSUPPORTED_FIELD} (đến trước kiểm giá trị); giá trị sai ({@code {}},
     * thiếu, {@code null}, sai kiểu, sai định dạng, quá dài) → {@code VALIDATION_ERROR} gộp lỗi mọi trường, {@code details} là tên
     * trường → thông điệp (không echo giá trị).
     *
     * @param body   byte của body, {@code null} nếu client không gửi body
     * @param mapper bộ đọc JSON cấu hình chặt của ứng dụng
     * @return yêu cầu đã chuẩn hóa
     * @throws ApiException khi body không hợp lệ theo các quy tắc trên
     */
    public static CreateRoleRequest parse(byte[] body, ObjectMapper mapper) {
        if (body == null || body.length == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST);
        }
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST);
        } catch (IOException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST);
        }
        if (root == null || root.isMissingNode() || !root.isObject()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST);
        }
        rejectUnsupportedFields(root);

        Map<String, String> errors = new LinkedHashMap<>();
        String code = code(root, errors);
        String name = name(root, errors);
        String description = description(root, errors);
        if (!errors.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, errors);
        }
        return new CreateRoleRequest(code, name, description);
    }

    /** Ném {@code UNSUPPORTED_FIELD} nếu có khóa ngoài danh sách; chỉ nhắc lại tên khóa an toàn. */
    private static void rejectUnsupportedFields(JsonNode root) {
        List<String> unsupported = new ArrayList<>();
        for (Iterator<String> names = root.fieldNames(); names.hasNext();) {
            String field = names.next();
            if (!SUPPORTED.contains(field)) {
                unsupported.add(field);
            }
        }
        if (unsupported.isEmpty()) {
            return;
        }
        Map<String, String> details = new LinkedHashMap<>();
        unsupported.stream().filter(n -> SAFE_FIELD_NAME.matcher(n).matches()).limit(MAX_ECHOED_FIELDS)
                .forEach(n -> details.put(n, ErrorCode.UNSUPPORTED_FIELD.getMessage()));
        throw new ApiException(ErrorCode.UNSUPPORTED_FIELD, details);
    }

    /** Đọc {@code code}: bắt buộc, chuỗi, cắt khoảng trắng, đúng định dạng rồi UPPERCASE ({@code Locale.ROOT}). */
    private static String code(JsonNode root, Map<String, String> errors) {
        String value = requiredText(root, CODE, errors);
        if (value == null) {
            return null;
        }
        if (!CODE_FORMAT.matcher(value).matches()) {
            errors.put(CODE, "Mã vai trò gồm 4 đến 50 ký tự là chữ cái không dấu, chữ số hoặc dấu gạch dưới");
            return null;
        }
        return value.toUpperCase(Locale.ROOT);
    }

    /** Đọc {@code name}: bắt buộc, chuỗi, cắt khoảng trắng, 1-100 ký tự. */
    private static String name(JsonNode root, Map<String, String> errors) {
        String value = requiredText(root, NAME, errors);
        if (value != null && value.codePointCount(0, value.length()) > MAX_NAME_LENGTH) {
            errors.put(NAME, "Tên vai trò tối đa 100 ký tự");
            return null;
        }
        if (value != null && hasControlCharacter(value)) {
            errors.put(NAME, CONTROL_CHARACTERS);
            return null;
        }
        return value;
    }

    /** Đọc {@code description}: vắng hoặc {@code null} → {@code null}; chuỗi cắt khoảng trắng, rỗng → {@code null}, tối đa 255. */
    private static String description(JsonNode root, Map<String, String> errors) {
        JsonNode node = root.get(DESCRIPTION);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            errors.put(DESCRIPTION, "Mô tả phải là chuỗi");
            return null;
        }
        String value = node.asText().strip();
        if (value.isEmpty()) {
            return null;
        }
        if (value.codePointCount(0, value.length()) > MAX_DESCRIPTION_LENGTH) {
            errors.put(DESCRIPTION, "Mô tả tối đa 255 ký tự");
            return null;
        }
        if (hasControlCharacter(value)) {
            errors.put(DESCRIPTION, CONTROL_CHARACTERS);
            return null;
        }
        return value;
    }

    /**
     * Có ký tự điều khiển C0 (U+0000 đến U+001F) ngoài tab, xuống dòng, CR, hoặc DEL (U+007F). NUL bị Postgres từ chối khi ghi
     * (sẽ thành 500) nên phải chặn sớm thành {@code VALIDATION_ERROR}.
     */
    private static boolean hasControlCharacter(String value) {
        return value.chars().anyMatch(c -> (c < 0x20 && c != '\t' && c != '\n' && c != '\r') || c == 0x7F);
    }

    /** Chuỗi bắt buộc: vắng, {@code null}, sai kiểu hoặc rỗng sau khi cắt → ghi lỗi và trả {@code null}. */
    private static String requiredText(JsonNode root, String field, Map<String, String> errors) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            errors.put(field, REQUIRED);
            return null;
        }
        if (!node.isTextual()) {
            errors.put(field, "Trường này phải là chuỗi");
            return null;
        }
        String value = node.asText().strip();
        if (value.isEmpty()) {
            errors.put(field, REQUIRED);
            return null;
        }
        return value;
    }

    /** Không in giá trị, chỉ cho biết có mô tả hay không. */
    @Override
    public String toString() {
        return "CreateRoleRequest[description=" + (description != null ? "present" : "absent") + "]";
    }
}
