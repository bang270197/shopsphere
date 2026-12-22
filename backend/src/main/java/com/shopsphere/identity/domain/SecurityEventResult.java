package com.shopsphere.identity.domain;

/** Kết quả của một sự kiện bảo mật (cột {@code user_security_events.result}); DB có check constraint cùng tập giá trị. */
public enum SecurityEventResult {
    /** Hành động thành công. */
    SUCCESS,
    /** Hành động thất bại. */
    FAILURE
}
