package com.shopsphere.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * Kiểm cấu hình đăng nhập (ticket 0031, việc 1) bind đúng từ {@code application.yml}: JWT (issuer, audience, 15 phút)
 * và chính sách khóa/cookie (5 lần, 15 phút, 7 ngày, cookie chưa {@code Secure} ở local).
 */
@SpringJUnitConfig(classes = AppPropertiesBindingTest.Config.class,
        initializers = ConfigDataApplicationContextInitializer.class)
@ActiveProfiles("test")
class AppPropertiesBindingTest {

    /** Cấu hình tối thiểu chỉ để bind {@link AppProperties}. */
    @EnableConfigurationProperties(AppProperties.class)
    static class Config {
    }

    @Autowired
    AppProperties props;

    /** TC-28/30: JWT hết hạn sau 15 phút, issuer và audience đúng hợp đồng. */
    @Test
    void jwtDefaultsMatchContract() {
        assertThat(props.jwt().issuer()).isEqualTo("shopsphere");
        assertThat(props.jwt().audience()).isEqualTo("shopsphere-api");
        assertThat(props.jwt().accessMinutes()).isEqualTo(15);
        assertThat(props.jwt().secret()).hasSizeGreaterThanOrEqualTo(32);
    }

    /** TC-19/20/30: ngưỡng khóa 5 lần, khóa 15 phút, refresh token 7 ngày, cookie không Secure ở cấu hình mặc định. */
    @Test
    void securityDefaultsMatchContract() {
        assertThat(props.security().maxFailedAttempts()).isEqualTo(5);
        assertThat(props.security().lockDurationMinutes()).isEqualTo(15);
        assertThat(props.security().refreshTokenDays()).isEqualTo(7);
        assertThat(props.security().refreshCookieSecure()).isFalse();
    }

    /** Thiếu hẳn cấu hình {@code app.security} thì dùng mặc định đầy đủ (không có giá trị 0). */
    @Test
    void missingSecurityBlockFallsBackToDefaults() {
        AppProperties.Security security = new AppProperties(null, null, null, null).security();
        assertThat(security.bcryptStrength()).isEqualTo(10);
        assertThat(security.maxFailedAttempts()).isEqualTo(5);
        assertThat(security.lockDurationMinutes()).isEqualTo(15);
        assertThat(security.refreshTokenDays()).isEqualTo(7);
    }

    /** CAPTCHA: TTL 300 giây, trần mặc định, secret trống ở test (ADR 0023 điểm 6); thiếu khối cấu hình dùng mặc định. */
    @Test
    void captchaDefaultsMatchContract() {
        assertThat(props.captcha().ttlSeconds()).isEqualTo(300);
        assertThat(props.captcha().maxChallenges()).isPositive();
        assertThat(props.captcha().hmacSecret()).isEmpty();
        AppProperties.Captcha missing = new AppProperties(null, null, null, null).captcha();
        assertThat(missing.ttlSeconds()).isEqualTo(300);
        assertThat(missing.maxChallenges()).isEqualTo(AppProperties.DEFAULT_CAPTCHA_MAX_CHALLENGES);
    }
}
