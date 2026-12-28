package com.shopsphere.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.common.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * Kiểm bean {@link PasswordEncoder} BCrypt, strength đọc từ {@code app.security.bcrypt-strength} (profile test = 4).
 * Ánh xạ TC (ticket 0027): TC-16, TC-17.
 */
@SpringJUnitConfig(classes = {PasswordEncoderConfig.class},
        initializers = ConfigDataApplicationContextInitializer.class)
@EnableConfigurationProperties(AppProperties.class)
@ActiveProfiles("test")
class PasswordEncoderTest {

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    AppProperties props;

    /** TC-16: hai lần băm cùng mật khẩu ra hai hash khác nhau, dài 60, dạng $2a$/$2b$, strength 4 từ cấu hình test. */
    @Test
    void bcryptHashesAreSaltedAndStrengthComesFromConfig() {
        String first = encoder.encode("StrongPass123");
        String second = encoder.encode("StrongPass123");

        assertThat(props.security().bcryptStrength()).isEqualTo(4);
        assertThat(encoder).isInstanceOf(BCryptPasswordEncoder.class);
        assertThat(first).isNotEqualTo(second).hasSize(60);
        assertThat(first).matches("^\\$2[ab]\\$04\\$.{53}$");
        assertThat(second).matches("^\\$2[ab]\\$04\\$.{53}$");
    }

    /** TC-16: mật khẩu đúng khớp, mật khẩu khác không khớp; không có tiền tố {id} của delegating encoder. */
    @Test
    void matchesOnlyTheRightPassword() {
        String hash = encoder.encode("StrongPass123");

        assertThat(encoder.matches("StrongPass123", hash)).isTrue();
        assertThat(encoder.matches("strongpass123", hash)).isFalse();
        assertThat(hash).doesNotStartWith("{");
    }

    /** TC-17: mật khẩu có ký tự Unicode vẫn băm và so khớp được. */
    @Test
    void handlesUnicodePasswords() {
        String hash = encoder.encode("Mật-khẩu-Mạnh-123");

        assertThat(encoder.matches("Mật-khẩu-Mạnh-123", hash)).isTrue();
        assertThat(encoder.matches("Mat-khau-Manh-123", hash)).isFalse();
    }

    /** Khi không cấu hình thì strength mặc định là 10. */
    @Test
    void defaultStrengthIsTen() {
        assertThat(new AppProperties(null, null, null, null).security().bcryptStrength()).isEqualTo(10);
    }

    /**
     * Hành vi thực tế đã đo của BCrypt (Spring Security 6.5) với NUL nhúng trong mật khẩu (ticket 0028 Phase 2): bản Java
     * <b>không</b> cắt tại NUL, nên hai mật khẩu chỉ khác phần sau NUL vẫn cho kết quả khác nhau. Các triển khai C/PHP lại
     * coi NUL là hết chuỗi, vì vậy API đăng ký vẫn từ chối NUL (xem {@code PasswordValidatorTest}).
     */
    @Test
    void javaBcryptDoesNotTruncateAtNul() {
        String hash = encoder.encode("abcd\u0000EFGH-secret");

        assertThat(encoder.matches("abcd\u0000EFGH-secret", hash)).isTrue();
        assertThat(encoder.matches("abcd\u0000OTHER-zzz", hash)).isFalse();
        assertThat(encoder.matches("abcd", hash)).isFalse();
    }
}
