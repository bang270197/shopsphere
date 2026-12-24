package com.shopsphere.common.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** Unit test {@link JwtSecretGuard} (TC-35): profile không phải test phải có {@code JWT_SECRET} dài ít nhất 32 byte. */
class JwtSecretGuardTest {

    private final JwtSecretGuard guard = new JwtSecretGuard();

    /** Dựng môi trường giả với profile và secret cho trước (secret null = không đặt). */
    private static MockEnvironment env(String profile, String secret) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profile);
        if (secret != null) {
            env.setProperty("app.jwt.secret", secret);
        }
        return env;
    }

    /** Thiếu secret ở dev và prod: không khởi động, thông báo nêu tên biến môi trường. */
    @Test
    void missingSecretIsRejectedOutsideTest() {
        for (String profile : new String[] {"dev", "prod", "staging"}) {
            assertThatThrownBy(() -> guard.postProcessEnvironment(env(profile, null), null))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("JWT_SECRET");
        }
    }

    /** Secret rỗng/toàn khoảng trắng bị từ chối. */
    @Test
    void blankSecretIsRejected() {
        assertThatThrownBy(() -> guard.postProcessEnvironment(env("dev", "   "), null))
                .isInstanceOf(IllegalStateException.class);
    }

    /** Secret ngắn hơn 32 byte bị từ chối; đúng 31 byte vẫn ngắn, thông báo không in giá trị secret. */
    @Test
    void shortSecretIsRejectedWithoutEchoingIt() {
        String thirtyOne = "a".repeat(31);
        assertThatThrownBy(() -> guard.postProcessEnvironment(env("dev", thirtyOne), null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("32")
                .hasMessageNotContaining(thirtyOne);
    }

    /** Độ dài tính theo BYTE UTF-8: 16 ký tự có dấu = 32 byte hợp lệ, 15 ký tự = 30 byte bị từ chối. */
    @Test
    void lengthIsMeasuredInBytes() {
        assertThatCode(() -> guard.postProcessEnvironment(env("dev", "ạ".repeat(11)), null))
                .as("11 ký tự x 3 byte = 33 byte").doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.postProcessEnvironment(env("dev", "ạ".repeat(10)), null))
                .as("10 ký tự x 3 byte = 30 byte").isInstanceOf(IllegalStateException.class);
    }

    /** Đúng 32 byte được chấp nhận ở dev và prod. */
    @Test
    void thirtyTwoBytesIsAccepted() {
        String ok = "k".repeat(32);
        assertThatCode(() -> guard.postProcessEnvironment(env("dev", ok), null)).doesNotThrowAnyException();
        assertThatCode(() -> guard.postProcessEnvironment(env("prod", ok), null)).doesNotThrowAnyException();
    }

    /** Profile test bỏ qua kiểm tra (secret test cố định trong application-test.yml). */
    @Test
    void testProfileIsSkipped() {
        assertThatCode(() -> guard.postProcessEnvironment(env("test", null), null)).doesNotThrowAnyException();
        assertThatCode(() -> guard.postProcessEnvironment(env("test", "ngan"), null)).doesNotThrowAnyException();
    }
}
