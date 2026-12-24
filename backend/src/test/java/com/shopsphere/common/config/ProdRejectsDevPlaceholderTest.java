package com.shopsphere.common.config;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** Khóa dev mặc định (dài hơn placeholder để qua kiểm 32 byte) vẫn bị profile prod từ chối (ticket 0031). */
class ProdRejectsDevPlaceholderTest {

    /** Giá trị mặc định của {@code application-dev.yml} không được dùng ở prod. */
    @Test
    void prodRejectsLongDevDefaultSecret() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        env.setProperty("app.jwt.secret", "CHANGE_ME_LOCAL_ONLY_dev_signing_key_do_not_use");
        env.setProperty("spring.datasource.password", "real-db-password");
        assertThatThrownBy(() -> new ProductionSecretsGuard().postProcessEnvironment(env, null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("JWT_SECRET");
    }
}
