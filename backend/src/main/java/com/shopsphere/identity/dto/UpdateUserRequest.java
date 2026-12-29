package com.shopsphere.identity.dto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.domain.UserStatus;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Nội dung đã chuẩn hóa và đã kiểm của {@code PATCH /api/v1/users/{id}} (ticket 0040, ADR 0026; body rỗng theo ADR 0027). Mỗi thành phần {@code null}
 * nghĩa là <b>vắng</b> (giữ nguyên giá trị hiện tại): trường {@code null} hay rỗng do client gửi không bao giờ tới được đây
 * vì {@link #parse} đã từ chối. {@code username} và {@code email} đã cắt khoảng trắng hai đầu (giữ nguyên hoa/thường);
 * {@code status} đã đúng một trong ba giá trị. Bản ghi này luôn có ít nhất một thành phần khác {@code null} khi tạo qua
 * {@link #parse}.
 * <p>
 * Không dùng {@code @Valid @RequestBody} vì cần phân biệt vắng/{@code null}/rỗng, tách trường lạ ({@code UNSUPPORTED_FIELD})
 * khỏi lỗi giá trị và dùng {@code INVALID_REQUEST} cho body rỗng hoặc không đọc được; việc đọc JSON thô nằm ở {@link #parse}.
 * {@link #toString()} chỉ cho biết trường nào có mặt, không in giá trị (email là dữ liệu cá nhân).
 *
 * @param username tên đăng nhập mới (đã cắt khoảng trắng), hoặc {@code null} nếu không đổi
 * @param email    email mới (đã cắt khoảng trắng), hoặc {@code null} nếu không đổi
 * @param status   trạng thái mới, hoặc {@code null} nếu không đổi
 */
public record UpdateUserRequest(String username, String email, UserStatus status) {

    private static final String USERNAME = "username";
    private static final String EMAIL = "email";
    private static final String STATUS = "status";

    /** Các trường được hỗ trợ; mọi khóa khác là {@code UNSUPPORTED_FIELD}. */
    private static final Set<String> SUPPORTED = Set.of(USERNAME, EMAIL, STATUS);

    /** Hợp đồng của design 3.3: 4-50 ký tự {@code A-Za-z0-9_.} (chỉ ASCII). */
    private static final Pattern USERNAME_FORMAT = Pattern.compile("[A-Za-z0-9_.]{4,50}");

    /** Email tối đa 255 ký tự, cùng quy tắc chặt với đăng ký. */
    private static final Pattern EMAIL_FORMAT = Pattern.compile(
            "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*"
                    + "@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"
                    + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+");

    private static final int MAX_EMAIL_LENGTH = 255;

    /** Tên trường lạ chỉ được nhắc lại khi ngắn và đơn giản (không echo dữ liệu kỳ quặc của client). */
    private static final Pattern SAFE_FIELD_NAME = Pattern.compile("[A-Za-z0-9_]{1,50}");

    private static final int MAX_ECHOED_FIELDS = 10;

    /**
     * Đọc và kiểm toàn bộ body trước khi ghi (atomic). Thứ tự: body vắng/rỗng/{@code {}}, JSON hỏng, dữ liệu thừa, khóa
     * trùng hoặc không phải object → {@code INVALID_REQUEST} (ticket 0041, ADR 0027 điểm 2: không còn mã riêng cho body rỗng); có trường lạ →
     * {@code UNSUPPORTED_FIELD} (đến trước kiểm giá trị, và không trường hợp lệ nào đi kèm được áp dụng); giá trị sai
     * ({@code null}, rỗng, sai định dạng, sai kiểu, status ngoài danh sách hoặc sai chữ hoa) → {@code VALIDATION_ERROR}
     * gộp lỗi mọi trường, {@code details} là tên trường → thông điệp (không echo giá trị).
     *
     * @param body   byte của body, {@code null} nếu client không gửi body
     * @param mapper bộ đọc JSON cấu hình chặt của ứng dụng
     * @return yêu cầu đã chuẩn hóa, có ít nhất một trường
     * @throws ApiException khi body không hợp lệ theo các quy tắc trên
     */
    public static UpdateUserRequest parse(byte[] body, ObjectMapper mapper) {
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
        // Body chỉ có khoảng trắng (MissingNode), không phải object hoặc {}: đều là INVALID_REQUEST (ADR 0027 điểm 2).
        if (root == null || root.isMissingNode() || !root.isObject() || root.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST);
        }
        rejectUnsupportedFields(root);

        Map<String, String> errors = new LinkedHashMap<>();
        String username = text(root, USERNAME, ErrorCode.UPDATE_USERNAME_INVALID, errors);
        if (username != null && !USERNAME_FORMAT.matcher(username).matches()) {
            errors.put(USERNAME, ErrorCode.UPDATE_USERNAME_INVALID.getMessage());
            username = null;
        }
        String email = text(root, EMAIL, ErrorCode.EMAIL_INVALID, errors);
        if (email != null && (email.length() > MAX_EMAIL_LENGTH || !EMAIL_FORMAT.matcher(email).matches())) {
            errors.put(EMAIL, ErrorCode.EMAIL_INVALID.getMessage());
            email = null;
        }
        UserStatus status = status(root, errors);
        if (!errors.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, errors);
        }
        return new UpdateUserRequest(username, email, status);
    }

    /** Ném {@code UNSUPPORTED_FIELD} nếu có khóa ngoài danh sách; chỉ nhắc lại tên khóa an toàn. */
    private static void rejectUnsupportedFields(JsonNode root) {
        List<String> unsupported = new ArrayList<>();
        for (Iterator<String> names = root.fieldNames(); names.hasNext();) {
            String name = names.next();
            if (!SUPPORTED.contains(name)) {
                unsupported.add(name);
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

    /**
     * Đọc một trường chuỗi: vắng → {@code null}; {@code null}, sai kiểu hoặc rỗng sau khi cắt → ghi lỗi và trả
     * {@code null}. Giá trị hợp lệ về dạng chuỗi được cắt khoảng trắng hai đầu (chỉ đầu/cuối).
     */
    private static String text(JsonNode root, String field, ErrorCode typeError, Map<String, String> errors) {
        if (!root.has(field)) {
            return null;
        }
        JsonNode node = root.get(field);
        if (node.isNull()) {
            errors.put(field, ErrorCode.FIELD_REQUIRED.getMessage());
            return null;
        }
        if (!node.isTextual()) {
            errors.put(field, typeError.getMessage());
            return null;
        }
        String value = node.asText().strip();
        if (value.isEmpty()) {
            errors.put(field, ErrorCode.FIELD_REQUIRED.getMessage());
            return null;
        }
        return value;
    }

    /** Đọc {@code status}: chỉ nhận đúng chữ hoa ACTIVE, LOCKED, DISABLED (không cắt khoảng trắng, không đổi hoa/thường). */
    private static UserStatus status(JsonNode root, Map<String, String> errors) {
        if (!root.has(STATUS)) {
            return null;
        }
        JsonNode node = root.get(STATUS);
        if (node.isNull()) {
            errors.put(STATUS, ErrorCode.FIELD_REQUIRED.getMessage());
            return null;
        }
        if (node.isTextual()) {
            for (UserStatus s : UserStatus.values()) {
                if (s.name().equals(node.asText())) {
                    return s;
                }
            }
        }
        errors.put(STATUS, ErrorCode.STATUS_INVALID.getMessage());
        return null;
    }

    /** Chỉ liệt kê tên các trường có mặt, không in giá trị (email là dữ liệu cá nhân, ADR 0026 điểm 10). */
    @Override
    public String toString() {
        List<String> present = new ArrayList<>();
        if (username != null) {
            present.add(USERNAME);
        }
        if (email != null) {
            present.add(EMAIL);
        }
        if (status != null) {
            present.add(STATUS);
        }
        return "UpdateUserRequest" + present;
    }
}
