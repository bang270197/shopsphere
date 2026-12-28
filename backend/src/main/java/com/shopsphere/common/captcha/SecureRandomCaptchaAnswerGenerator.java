package com.shopsphere.common.captcha;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/** Sinh đáp án bằng {@link SecureRandom} (ADR 0023 điểm 6); mỗi ký tự chọn độc lập, đều trên bộ ký tự. */
@Component
public class SecureRandomCaptchaAnswerGenerator implements CaptchaAnswerGenerator {

    private final SecureRandom random = new SecureRandom();

    /** {@inheritDoc} */
    @Override
    public String next() {
        StringBuilder answer = new StringBuilder(CaptchaAlphabet.LENGTH);
        for (int i = 0; i < CaptchaAlphabet.LENGTH; i++) {
            answer.append(CaptchaAlphabet.CHARS.charAt(random.nextInt(CaptchaAlphabet.CHARS.length())));
        }
        return answer.toString();
    }
}
