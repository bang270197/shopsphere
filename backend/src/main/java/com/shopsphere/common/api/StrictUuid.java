package com.shopsphere.common.api;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Đọc UUID từ đường dẫn một cách chặt (ticket 0039, ADR 0025). {@link UUID#fromString(String)} nới rất rộng (chấp nhận
 * {@code 1-1-1-1-1}, chữ số không phải ASCII...), còn bộ chuyển kiểu của Spring còn cắt khoảng trắng hai đầu, nên không dùng
 * trực tiếp cho giá trị người dùng gửi. Chỉ nhận đúng dạng 8-4-4-4-12 chữ số hex ASCII (hoa/thường đều được); sai thì
 * {@code INVALID_UUID} (400) và thông điệp lỗi không bao giờ chứa giá trị đã gửi.
 */
public final class StrictUuid {

    /** Dạng chuẩn 8-4-4-4-12, chỉ hex ASCII; {@code matches()} đòi khớp toàn chuỗi nên không có ký tự thừa hay xuống dòng. */
    private static final Pattern FORMAT = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** Lớp tiện ích chỉ có hàm tĩnh, không tạo đối tượng. */
    private StrictUuid() {
    }

    /**
     * Đọc UUID từ chuỗi.
     *
     * @param value chuỗi người dùng gửi (có thể null)
     * @return UUID tương ứng
     * @throws ApiException {@code INVALID_UUID} (400) nếu null hoặc không đúng dạng chuẩn
     */
    public static UUID parse(String value) {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new ApiException(ErrorCode.INVALID_UUID);
        }
        return UUID.fromString(value);
    }
}
