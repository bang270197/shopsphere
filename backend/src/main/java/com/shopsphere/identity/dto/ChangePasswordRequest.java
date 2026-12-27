package com.shopsphere.identity.dto;

import com.shopsphere.identity.dto.validation.ValidPassword;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/**
 * Body của {@code POST /api/v1/auth/change-password} (ticket 0034, ADR 0022). Không có {@code userId}: danh tính lấy từ
 * {@code sub} của access token, không bao giờ từ client; trường lạ bị từ chối ở tầng JSON. Cả ba mật khẩu <b>không bao
 * giờ</b> bị cắt khoảng trắng hay chuẩn hóa. Mật khẩu mới theo cùng chính sách của đăng ký ({@link ValidPassword}: tối thiểu
 * 8 ký tự, tối đa 72 byte UTF-8); mật khẩu hiện tại chỉ cần không rỗng (nó được so với bản băm, không áp chính sách).
 * {@code toString()} không in mật khẩu (ADR 0015 điểm 5).
 *
 * @param currentPassword    mật khẩu hiện tại (chỉ tồn tại trong bộ nhớ, không lưu, không log)
 * @param newPassword        mật khẩu mới
 * @param confirmNewPassword nhập lại mật khẩu mới, chỉ để so khớp
 */
public record ChangePasswordRequest(
        @NotEmpty(message = "FIELD_REQUIRED") String currentPassword,
        @NotNull(message = "FIELD_REQUIRED") @ValidPassword String newPassword,
        @NotNull(message = "FIELD_REQUIRED") String confirmNewPassword) {

    /** Không in bất kỳ mật khẩu nào. */
    @Override
    public String toString() {
        return "ChangePasswordRequest[***]";
    }
}
