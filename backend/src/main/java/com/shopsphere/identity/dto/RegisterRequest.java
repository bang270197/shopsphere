package com.shopsphere.identity.dto;

import com.shopsphere.identity.dto.validation.UnicodeText;
import com.shopsphere.identity.dto.validation.ValidEmail;
import com.shopsphere.identity.dto.validation.ValidFullName;
import com.shopsphere.identity.dto.validation.ValidPassword;
import com.shopsphere.identity.dto.validation.ValidPhone;
import com.shopsphere.identity.dto.validation.ValidUsername;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Body của {@code POST /api/v1/auth/register}. Không có trường vai trò/trạng thái: client không bao giờ chọn quyền
 * (ADR 0013); trường lạ bị từ chối ở tầng JSON. Chuẩn hóa: constructor cắt khoảng trắng đầu/cuối của username, email,
 * phone bằng {@code String.strip()} và của fullName bằng {@link UnicodeText#strip} (gồm NBSP, U+2007, U+202F, U+3000;
 * giữ nguyên hoa/thường) <b>trước</b> khi validate, nên validator luôn thấy giá trị đã cắt; mật khẩu
 * và xác nhận mật khẩu <b>không bao giờ</b> bị cắt. {@code toString()} không in mật khẩu (ADR 0015 điểm 5).
 *
 * @param username        tên đăng nhập
 * @param email           email
 * @param password        mật khẩu thô (chỉ tồn tại trong bộ nhớ, không lưu, không log)
 * @param confirmPassword nhập lại mật khẩu, chỉ để so khớp
 * @param fullName        họ và tên
 * @param phone           số điện thoại 10 chữ số
 */
public record RegisterRequest(
        @NotBlank(message = "FIELD_REQUIRED") @ValidUsername String username,
        @NotBlank(message = "FIELD_REQUIRED") @ValidEmail String email,
        @NotNull(message = "FIELD_REQUIRED") @ValidPassword String password,
        @NotNull(message = "FIELD_REQUIRED") String confirmPassword,
        @NotBlank(message = "FIELD_REQUIRED") @ValidFullName String fullName,
        @NotBlank(message = "FIELD_REQUIRED") @ValidPhone String phone) {

    /** Cắt khoảng trắng các trường hồ sơ (không đụng tới mật khẩu). */
    public RegisterRequest {
        username = strip(username);
        email = strip(email);
        fullName = UnicodeText.strip(fullName);
        phone = strip(phone);
    }

    /** Cắt khoảng trắng theo {@code String.strip()} (không gồm NBSP) ở hai đầu; {@code null} giữ nguyên. */
    private static String strip(String value) {
        return value == null ? null : value.strip();
    }

    /** Chỉ in username và email; tuyệt đối không in mật khẩu, xác nhận mật khẩu hay số điện thoại. */
    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", email=" + email + "]";
    }
}
