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
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Nội dung đã chuẩn hóa và đã kiểm của {@code PATCH /api/v1/roles/{id}} (ticket 0045, ADR 0031). Phân biệt trường <b>vắng</b>
 * (giữ nguyên) với trường gửi {@code null}: {@code name} và {@code assignable} là {@code null} khi vắng (gửi {@code null} bị từ
 * chối ở {@link #parse}); {@code description} có cờ {@link #descriptionPresent} vì {@code null} là giá trị hợp lệ (xóa mô tả).
 * Luôn có ít nhất một trường có mặt khi tạo qua {@link #parse}.
 * <p>
 * Không dùng {@code @Valid @RequestBody} vì cần tách trường lạ ({@code UNSUPPORTED_FIELD}) khỏi lỗi giá trị, không ép kiểu và dùng
 * {@code INVALID_REQUEST} cho body vắng/rỗng/không đọc được (cùng mẫu {@code UpdateUserRequest}, {@code CreateRoleRequest}).
 * {@link #toString()} chỉ cho biết trường nào có mặt, không in giá trị.
 *
 * @param name               tên mới (đã cắt khoảng trắng, 1-100 ký tự), hoặc {@code null} nếu không đổi
 * @param descriptionPresent {@code true} nếu client gửi {@code description} (kể cả {@code null}, rỗng)
 * @param description        mô tả mới đã cắt, {@code null} nếu xóa mô tả (chỉ có nghĩa khi {@code descriptionPresent})
 * @param assignable         giá trị mới của {@code isAssignable}, hoặc {@code null} nếu không đổi
 */
public record UpdateRoleRequest(String name, boolean descriptionPresent, String description, Boolean assignable) {

    private static final String NAME = "name";
    private static final String DESCRIPTION = "description";
    private static final String IS_ASSIGNABLE = "isAssignable";

    /** Các trường được hỗ trợ; mọi khóa khác ({@code code}, {@code id}, {@code isSystem}, {@code permissions}...) là {@code UNSUPPORTED_FIELD}. */
    private static final Set<String> SUPPORTED = Set.of(NAME, DESCRIPTION, IS_ASSIGNABLE);

    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_DESCRIPTION_LENGTH = 255;

    /** Tên trường lạ chỉ được nhắc lại khi ngắn và đơn giản (không echo dữ liệu kỳ quặc của client). */
    private static final Pattern SAFE_FIELD_NAME = Pattern.compile("[A-Za-z0-9_]{1,50}");

    private static final int MAX_ECHOED_FIELDS = 10;

    private static final String REQUIRED = ErrorCode.FIELD_REQUIRED.getMessage();

    /**
     * Đọc và kiểm toàn bộ body trước khi ghi. Thứ tự: body vắng/rỗng, JSON hỏng, dữ liệu thừa, khóa trùng, không phải object hoặc
     * {@code {}} → {@code INVALID_REQUEST}; có trường lạ → {@code UNSUPPORTED_FIELD} (đến trước kiểm giá trị, không trường hợp lệ
     * nào đi kèm được áp dụng); giá trị sai ({@code null}, rỗng, quá dài, sai kiểu, ký tự điều khiển) → {@code VALIDATION_ERROR} gộp
     * lỗi mọi trường, {@code details} là tên trường → thông điệp (không echo giá trị).
     *
     * @param body   byte của body, {@code null} nếu client không gửi body
     * @param mapper bộ đọc JSON cấu hình chặt của ứng dụng
     * @return yêu cầu đã chuẩn hóa, có ít nhất một trường
     * @throws ApiException khi body không hợp lệ theo các quy tắc trên
     */
    public static UpdateRoleRequest parse(byte[] body, ObjectMapper mapper) {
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
        if (root == null || root.isMissingNode() || !root.isObject() || root.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST);
        }
        rejectUnsupportedFields(root);

        Map<String, String> errors = new LinkedHashMap<>();
        String name = name(root, errors);
        boolean descriptionPresent = root.has(DESCRIPTION);
        String description = description(root, errors);
        Boolean assignable = assignable(root, errors);
        if (!errors.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, errors);
        }
        return new UpdateRoleRequest(name, descriptionPresent, description, assignable);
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

    /** Đọc {@code name}: vắng → {@code null}; {@code null}, sai kiểu, rỗng, quá 100 ký tự hoặc có ký tự điều khiển → ghi lỗi. */
    private static String name(JsonNode root, Map<String, String> errors) {
        if (!root.has(NAME)) {
            return null;
        }
        JsonNode node = root.get(NAME);
        if (node.isNull()) {
            errors.put(NAME, REQUIRED);
            return null;
        }
        if (!node.isTextual()) {
            errors.put(NAME, "Trường này phải là chuỗi");
            return null;
        }
        String value = node.asText().strip();
        if (value.isEmpty()) {
            errors.put(NAME, REQUIRED);
            return null;
        }
        if (value.codePointCount(0, value.length()) > MAX_NAME_LENGTH) {
            errors.put(NAME, "Tên vai trò tối đa 100 ký tự");
            return null;
        }
        if (CreateRoleRequest.hasControlCharacter(value)) {
            errors.put(NAME, CreateRoleRequest.CONTROL_CHARACTERS);
            return null;
        }
        return value;
    }

    /** Đọc {@code description}: vắng, {@code null}, rỗng hay toàn khoảng trắng → {@code null}; chuỗi cắt khoảng trắng, tối đa 255 ký tự. */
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
        if (CreateRoleRequest.hasControlCharacter(value)) {
            errors.put(DESCRIPTION, CreateRoleRequest.CONTROL_CHARACTERS);
            return null;
        }
        return value;
    }

    /** Đọc {@code isAssignable}: vắng → {@code null}; chỉ nhận boolean thật (không {@code null}, không ép kiểu từ chuỗi/số). */
    private static Boolean assignable(JsonNode root, Map<String, String> errors) {
        if (!root.has(IS_ASSIGNABLE)) {
            return null;
        }
        JsonNode node = root.get(IS_ASSIGNABLE);
        if (!node.isBoolean()) {
            errors.put(IS_ASSIGNABLE, node.isNull() ? REQUIRED : "Trường này phải là true hoặc false");
            return null;
        }
        return node.booleanValue();
    }

    /** Chỉ liệt kê tên các trường có mặt, không in giá trị. */
    @Override
    public String toString() {
        List<String> present = new ArrayList<>();
        if (name != null) {
            present.add(NAME);
        }
        if (descriptionPresent) {
            present.add(DESCRIPTION);
        }
        if (assignable != null) {
            present.add(IS_ASSIGNABLE);
        }
        return "UpdateRoleRequest" + present;
    }
}
