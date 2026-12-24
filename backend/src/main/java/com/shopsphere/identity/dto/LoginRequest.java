package com.shopsphere.identity.dto;

import com.shopsphere.identity.dto.validation.UnicodeText;
import com.shopsphere.identity.dto.validation.ValidIdentifier;
import com.shopsphere.identity.dto.validation.ValidPassword;
import jakarta.validation.constraints.NotNull;

/**
 * Body của {@code POST /api/v1/auth/login} (ADR 0019). Không có trường vai trò/trạng thái/token: client không bao giờ
 * chọn quyền (ADR 0013); trường lạ bị từ chối ở tầng JSON. Constructor cắt khoảng trắng Unicode ở hai đầu
 * {@code identifier} (giữ nguyên hoa/thường, việc so không phân biệt hoa/thường do truy vấn lo) <b>trước</b> khi validate;
 * mật khẩu <b>không bao giờ</b> bị cắt hay chuẩn hóa. Mật khẩu ngắn hơn 8 ký tự bị từ chối ở đây (400, không tính vào bộ
 * đếm khóa, ADR 0019 điểm 13). {@code toString()} không in gì có thể nhạy cảm.
 *
 * @param identifier username hoặc email
 * @param password   mật khẩu thô (chỉ tồn tại trong bộ nhớ, không lưu, không log)
 */
public record LoginRequest(
        @NotNull(message = "FIELD_REQUIRED") @ValidIdentifier String identifier,
        @NotNull(message = "FIELD_REQUIRED") @ValidPassword String password) {

    /** Cắt khoảng trắng của identifier (không đụng tới mật khẩu). */
    public LoginRequest {
        identifier = UnicodeText.strip(identifier);
    }

    /** Không in mật khẩu và cũng không in identifier (có thể là email): ADR 0019 điểm 12. */
    @Override
    public String toString() {
        return "LoginRequest[identifier=***, password=***]";
    }
}
