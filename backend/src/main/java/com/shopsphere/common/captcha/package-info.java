/**
 * Hạ tầng CAPTCHA ảnh dùng chung (ticket 0035, ADR 0023): sinh đáp án, vẽ ảnh PNG, băm HMAC, kho challenge. Không biết
 * module nghiệp vụ nào; {@code CaptchaService} của module identity ghép các thành phần này.
 */
package com.shopsphere.common.captcha;
