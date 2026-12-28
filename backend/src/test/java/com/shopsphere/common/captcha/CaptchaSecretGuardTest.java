package com.shopsphere.common.captcha;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.common.config.CaptchaSecretGuard;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** CAP-27: profile không phải dev/test phải đặt {@code CAPTCHA_HMAC_SECRET} (>= 32 byte), nếu không từ chối khởi động. */
class CaptchaSecretGuardTest {

    private final CaptchaSecretGuard guard = new CaptchaSecretGuard();

    private static MockEnvironment env(String profile, String secret) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profile);
        if (secret != null) {
            env.setProperty("app.captcha.hmac-secret", secret);
        }
        return env;
    }

    /** Thiếu hoặc rỗng ở prod và profile lạ: từ chối, thông báo nêu tên biến. */
    @Test
    void missingOrBlankSecretIsRejectedOutsideDevAndTest() {
        for (String profile : new String[] {"prod", "staging"}) {
            assertThatThrownBy(() -> guard.postProcessEnvironment(env(profile, null), null))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("CAPTCHA_HMAC_SECRET");
            assertThatThrownBy(() -> guard.postProcessEnvironment(env(profile, "  "), null))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    /** Ngắn hơn 32 byte bị từ chối và không in giá trị. */
    @Test
    void shortSecretIsRejectedWithoutEchoing() {
        String shortSecret = "x".repeat(31);
        assertThatThrownBy(() -> guard.postProcessEnvironment(env("prod", shortSecret), null))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining(shortSecret);
    }

    /** Đủ 32 byte được chấp nhận ở prod. */
    @Test
    void validSecretIsAccepted() {
        assertThatCode(() -> guard.postProcessEnvironment(env("prod", "x".repeat(32)), null))
                .doesNotThrowAnyException();
    }

    /** dev và test được phép để trống (secret ngẫu nhiên mỗi lần khởi động). */
    @Test
    void devAndTestMayLeaveItBlank() {
        assertThatCode(() -> guard.postProcessEnvironment(env("dev", null), null)).doesNotThrowAnyException();
        assertThatCode(() -> guard.postProcessEnvironment(env("test", null), null)).doesNotThrowAnyException();
    }
}
