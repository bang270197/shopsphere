package com.shopsphere.common.security;

import com.shopsphere.common.error.ErrorCode;
import lombok.Getter;
import org.springframework.security.core.AuthenticationException;

/**
 * Lỗi xác thực access token Bearer (ADR 0020). Mang {@link ErrorCode} 401 cụ thể để entry point trả đúng mã; thông
 * điệp là mã lỗi, không bao giờ chứa chuỗi token hay chi tiết của thư viện JWT.
 */
@Getter
public class AccessTokenException extends AuthenticationException {

    private final transient ErrorCode errorCode;

    /** Tạo lỗi với mã 401 cho trước (một trong bốn mã token). */
    public AccessTokenException(ErrorCode errorCode) {
        super(errorCode.getCode());
        this.errorCode = errorCode;
    }
}
