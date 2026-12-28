package com.shopsphere.common.captcha;

/** Kho challenge không dùng được (đầy hoặc lỗi hạ tầng); service đổi thành 503 (ADR 0023 điểm 6). */
public class CaptchaStoreException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Thông điệp không được chứa đáp án, HMAC hay secret. */
    public CaptchaStoreException(String message) {
        super(message);
    }
}
