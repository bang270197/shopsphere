package com.shopsphere.identity.service;

import com.shopsphere.identity.domain.User;
import java.util.List;

/**
 * Kết quả quyết định đăng nhập do {@link LoginWriter} trả sau khi transaction đã commit. Dùng giá trị trả về thay vì ném
 * exception để các sự kiện thất bại và bộ đếm được commit dù phản hồi là 401/423 (ADR 0019 điểm 11). Chỉ
 * {@link Kind#SUCCESS} mới có người dùng, vai trò, quyền và refresh token.
 *
 * @param kind         loại kết quả
 * @param user         tài khoản đã xác thực (chỉ khi thành công)
 * @param roles        mã vai trò hiệu lực (chỉ khi thành công), sắp xếp
 * @param permissions  mã quyền hiệu lực (chỉ khi thành công), sắp xếp
 * @param refreshToken refresh token vừa phát (chỉ khi thành công)
 */
public record LoginOutcome(Kind kind, User user, List<String> roles, List<String> permissions,
        RefreshTokenService.IssuedRefreshToken refreshToken) {

    /** Loại kết quả quyết định đăng nhập. */
    public enum Kind {
        /** Đăng nhập thành công, đã phát refresh token. */
        SUCCESS,
        /** Thất bại chung: sai mật khẩu, tài khoản DISABLED, khóa tay hoặc đang khóa mà sai mật khẩu (401). */
        INVALID_CREDENTIALS,
        /** Đang khóa tạm còn hạn và mật khẩu đúng (423). */
        ACCOUNT_LOCKED
    }

    /** Kết quả thất bại chung, không mang dữ liệu. */
    static LoginOutcome invalidCredentials() {
        return new LoginOutcome(Kind.INVALID_CREDENTIALS, null, List.of(), List.of(), null);
    }

    /** Kết quả đang bị khóa tạm, không mang dữ liệu. */
    static LoginOutcome accountLocked() {
        return new LoginOutcome(Kind.ACCOUNT_LOCKED, null, List.of(), List.of(), null);
    }

    /** Kết quả thành công kèm dữ liệu để phát access token. */
    static LoginOutcome success(User user, List<String> roles, List<String> permissions,
            RefreshTokenService.IssuedRefreshToken refreshToken) {
        return new LoginOutcome(Kind.SUCCESS, user, roles, permissions, refreshToken);
    }
}
