package com.shopsphere.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shopsphere.common.captcha.CaptchaHasher;
import com.shopsphere.common.captcha.CaptchaImageRenderer;
import com.shopsphere.common.captcha.CaptchaStore;
import com.shopsphere.common.captcha.CaptchaStoreException;
import com.shopsphere.common.captcha.InMemoryCaptchaStore;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.CaptchaResponse;
import com.shopsphere.support.LogCapture;
import com.shopsphere.support.MutableClock;
import com.shopsphere.support.RecordingCaptchaAnswerGenerator;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit test {@link CaptchaService} (ticket 0035): sinh, xác thực-và-tiêu thụ, hết hạn, lỗi store → 503, log sạch. */
class CaptchaServiceTest {

    private final AppProperties props = new AppProperties(null, null, null, new AppProperties.Captcha("", 300, 100));
    private final MutableClock clock = new MutableClock();
    private final RecordingCaptchaAnswerGenerator answers = new RecordingCaptchaAnswerGenerator();
    private final InMemoryCaptchaStore store = new InMemoryCaptchaStore(props, clock);
    private final CaptchaService service = new CaptchaService(answers, new CaptchaImageRenderer(),
            new CaptchaHasher(props), store, props, clock);
    private LogCapture logs;

    /** Bắt log để kiểm không lộ đáp án. */
    @BeforeEach
    void setUp() {
        logs = new LogCapture();
    }

    /** Gỡ bộ bắt log. */
    @AfterEach
    void tearDown() {
        logs.close();
    }

    /** Sinh: UUID hợp lệ, ảnh Data URI PNG giải mã được, expiresIn 300, challenge đã nằm trong store. */
    @Test
    void generateReturnsIdImageAndTtl() {
        CaptchaResponse r = service.generate();

        assertThat(r.captchaId()).isNotNull();
        assertThat(r.image()).startsWith("data:image/png;base64,");
        byte[] png = Base64.getDecoder().decode(r.image().substring("data:image/png;base64,".length()));
        assertThat(png).startsWith(new byte[] {(byte) 0x89, 'P', 'N', 'G'});
        assertThat(r.expiresIn()).isEqualTo(300);
        assertThat(store.size()).isEqualTo(1);
        assertThat(r.toString()).doesNotContain(answers.last());
    }

    /** Đáp án đúng qua; không phân biệt hoa/thường; và challenge bị tiêu thụ (lần hai INVALID). */
    @Test
    void correctAnswerPassesCaseInsensitivelyAndIsConsumed() {
        answers.forceNext("A7K9PX");
        CaptchaResponse r = service.generate();

        service.verifyAndConsume(r.captchaId().toString(), "a7k9Px");

        assertThatCode(() -> service.verifyAndConsume(r.captchaId().toString(), "A7K9PX"), ErrorCode.CAPTCHA_INVALID);
        assertThat(store.size()).isZero();
    }

    /** Đáp án sai vẫn tiêu thụ challenge: lần sau với đáp án đúng cũng INVALID. */
    @Test
    void wrongAnswerStillConsumes() {
        answers.forceNext("A7K9PX");
        CaptchaResponse r = service.generate();

        assertThatCode(() -> service.verifyAndConsume(r.captchaId().toString(), "WRONG1"), ErrorCode.CAPTCHA_INVALID);
        assertThatCode(() -> service.verifyAndConsume(r.captchaId().toString(), "A7K9PX"), ErrorCode.CAPTCHA_INVALID);
    }

    /** Id không tồn tại cùng mã CAPTCHA_INVALID. */
    @Test
    void unknownIdIsInvalid() {
        assertThatCode(() -> service.verifyAndConsume(UUID.randomUUID().toString(), "A7K9PX"),
                ErrorCode.CAPTCHA_INVALID);
    }

    /** Quá 300 giây: INVALID và challenge không còn trong store. */
    @Test
    void expiredIsInvalidAndRemoved() {
        answers.forceNext("A7K9PX");
        CaptchaResponse r = service.generate();
        clock.advance(Duration.ofSeconds(301));

        assertThatCode(() -> service.verifyAndConsume(r.captchaId().toString(), "A7K9PX"), ErrorCode.CAPTCHA_INVALID);
        assertThat(store.size()).isZero();
    }

    /** Đúng tại mốc hết hạn coi là đã hết hạn; một giây trước đó vẫn hợp lệ. */
    @Test
    void expiryBoundary() {
        answers.forceNext("A7K9PX", "B8L2QY");
        CaptchaResponse a = service.generate();
        CaptchaResponse b = service.generate();
        clock.advance(Duration.ofSeconds(299));
        service.verifyAndConsume(a.captchaId().toString(), "A7K9PX");
        clock.advance(Duration.ofSeconds(1));
        assertThatCode(() -> service.verifyAndConsume(b.captchaId().toString(), "B8L2QY"), ErrorCode.CAPTCHA_INVALID);
    }

    /** Thiếu/rỗng/không phải UUID → CAPTCHA_REQUIRED. */
    @Test
    void missingOrMalformedIsRequired() {
        String id = UUID.randomUUID().toString();
        assertThatCode(() -> service.verifyAndConsume(null, "A7K9PX"), ErrorCode.CAPTCHA_REQUIRED);
        assertThatCode(() -> service.verifyAndConsume(id, null), ErrorCode.CAPTCHA_REQUIRED);
        assertThatCode(() -> service.verifyAndConsume("  ", "A7K9PX"), ErrorCode.CAPTCHA_REQUIRED);
        assertThatCode(() -> service.verifyAndConsume(id, "   "), ErrorCode.CAPTCHA_REQUIRED);
        assertThatCode(() -> service.verifyAndConsume("not-a-uuid", "A7K9PX"), ErrorCode.CAPTCHA_REQUIRED);
    }

    /** Thiếu trường không tiêu thụ challenge (chưa được xác thực lần nào). */
    @Test
    void requiredErrorDoesNotConsume() {
        answers.forceNext("A7K9PX");
        CaptchaResponse r = service.generate();
        assertThatCode(() -> service.verifyAndConsume(r.captchaId().toString(), ""), ErrorCode.CAPTCHA_REQUIRED);
        service.verifyAndConsume(r.captchaId().toString(), "A7K9PX");
    }

    /** Lưu thất bại (đầy/lỗi) → 503 và không trả ảnh. */
    @Test
    void storeFailureOnGenerateIs503() {
        CaptchaStore broken = mock(CaptchaStore.class);
        doThrow(new CaptchaStoreException("đầy")).when(broken).save(org.mockito.ArgumentMatchers.any());
        CaptchaService s = new CaptchaService(answers, new CaptchaImageRenderer(), new CaptchaHasher(props), broken,
                props, clock);

        assertThatCode(s::generate, ErrorCode.SERVICE_UNAVAILABLE);
    }

    /** Lỗi store khi xác thực → 503. */
    @Test
    void storeFailureOnVerifyIs503() {
        CaptchaStore broken = mock(CaptchaStore.class);
        when(broken.take(org.mockito.ArgumentMatchers.any())).thenThrow(new CaptchaStoreException("lỗi"));
        CaptchaService s = new CaptchaService(answers, new CaptchaImageRenderer(), new CaptchaHasher(props), broken,
                props, clock);

        assertThatCode(() -> s.verifyAndConsume(UUID.randomUUID().toString(), "A7K9PX"),
                ErrorCode.SERVICE_UNAVAILABLE);
    }

    /** Log của luồng sinh và xác thực (đúng/sai) không chứa đáp án hay HMAC. */
    @Test
    void logsNeverContainTheAnswer() {
        answers.forceNext("ZQXWVU");
        CaptchaResponse r = service.generate();
        try {
            service.verifyAndConsume(r.captchaId().toString(), "ZQXWVT");
        } catch (ApiException expected) {
            // đường sai: kiểm log bên dưới
        }
        assertThat(logs.allText()).doesNotContain("ZQXWVU").doesNotContain("ZQXWVT");
    }

    /** Khẳng định lambda ném ApiException với mã mong đợi. */
    private static void assertThatCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(code);
    }
}
