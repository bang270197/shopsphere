package com.shopsphere.common.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ProductionSecretsGuardTest {

    private final ProductionSecretsGuard guard = new ProductionSecretsGuard();

    private MockEnvironment env(String profile, String jwt, String dbPassword) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profile);
        if (jwt != null) {
            env.setProperty("app.jwt.secret", jwt);
        }
        if (dbPassword != null) {
            env.setProperty("spring.datasource.password", dbPassword);
        }
        return env;
    }

    @Test
    void prodRejectsPlaceholderJwtSecret() {
        MockEnvironment env = env("prod", "CHANGE_ME_LOCAL_ONLY", "real-db-password");
        assertThatThrownBy(() -> guard.postProcessEnvironment(env, null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("JWT_SECRET");
    }

    @Test
    void prodRejectsPlaceholderDatabasePassword() {
        MockEnvironment env = env("prod", "a-real-long-random-secret", "CHANGE_ME_LOCAL_ONLY");
        assertThatThrownBy(() -> guard.postProcessEnvironment(env, null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("SPRING_DATASOURCE_PASSWORD");
    }

    @Test
    void prodRejectsMissingSecret() {
        MockEnvironment env = env("prod", null, "real-db-password");
        assertThatThrownBy(() -> guard.postProcessEnvironment(env, null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodAcceptsRealSecrets() {
        MockEnvironment env = env("prod", "a-real-long-random-secret", "real-db-password");
        assertThatCode(() -> guard.postProcessEnvironment(env, null)).doesNotThrowAnyException();
    }

    @Test
    void devToleratesPlaceholders() {
        MockEnvironment env = env("dev", "CHANGE_ME_LOCAL_ONLY", "CHANGE_ME_LOCAL_ONLY");
        assertThatCode(() -> guard.postProcessEnvironment(env, null)).doesNotThrowAnyException();
    }
}
