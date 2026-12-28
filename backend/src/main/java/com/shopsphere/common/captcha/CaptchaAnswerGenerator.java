package com.shopsphere.common.captcha;

/** Bộ sinh đáp án CAPTCHA; tách thành interface để test thay thế mà không lộ đáp án qua API. */
public interface CaptchaAnswerGenerator {

    /** Sinh một đáp án mới gồm {@link CaptchaAlphabet#LENGTH} ký tự thuộc {@link CaptchaAlphabet#CHARS}. */
    String next();
}
