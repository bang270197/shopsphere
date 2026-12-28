package com.shopsphere.support;

import com.shopsphere.common.captcha.CaptchaAnswerGenerator;
import com.shopsphere.common.captcha.SecureRandomCaptchaAnswerGenerator;
import java.util.ArrayDeque;
import java.util.Deque;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Hook test cho CAPTCHA (ticket 0035): đáp án không bao giờ lộ qua API, nên test thay bộ sinh đáp án bằng bản này (được
 * quét vào ngữ cảnh test vì nằm dưới {@code com.shopsphere}, ưu tiên hơn bộ sinh thật). Nó sinh đáp án thật như cũ, chỉ
 * ghi nhớ đáp án vừa sinh để test đọc bằng {@link #last()}; có thể ép các đáp án kế tiếp bằng {@link #forceNext}.
 */
@Component
@Primary
public class RecordingCaptchaAnswerGenerator implements CaptchaAnswerGenerator {

    private final CaptchaAnswerGenerator delegate = new SecureRandomCaptchaAnswerGenerator();
    private final Deque<String> forced = new ArrayDeque<>();
    private volatile String last;

    /** Đáp án sinh ra gần nhất. */
    public String last() {
        return last;
    }

    /** Ép (theo thứ tự) các đáp án của những lần sinh kế tiếp. */
    public synchronized void forceNext(String... answers) {
        for (String answer : answers) {
            forced.addLast(answer);
        }
    }

    /** {@inheritDoc} */
    @Override
    public synchronized String next() {
        String answer = forced.isEmpty() ? delegate.next() : forced.pollFirst();
        last = answer;
        return answer;
    }
}
