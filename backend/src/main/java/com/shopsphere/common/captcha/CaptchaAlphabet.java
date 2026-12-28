package com.shopsphere.common.captcha;

/** Bộ ký tự và độ dài đáp án CAPTCHA (ADR 0023 điểm 6). */
public final class CaptchaAlphabet {

    /** Chữ hoa và chữ số, đã bỏ ký tự dễ nhầm {@code 0 O 1 I L} (31 ký tự). */
    public static final String CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    /** Số ký tự của đáp án. */
    public static final int LENGTH = 6;

    /** Lớp hằng số, không tạo đối tượng. */
    private CaptchaAlphabet() {
    }
}
