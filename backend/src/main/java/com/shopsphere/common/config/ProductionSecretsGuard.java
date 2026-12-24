package com.shopsphere.common.config;

import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

/**
 * Refuses to start the {@code prod} profile while a secret is missing or still the local-only placeholder
 * (or any value that starts with it, such as the longer dev signing key default).
 * Runs as an environment post-processor so it fails before any connection is opened.
 */
public class ProductionSecretsGuard implements EnvironmentPostProcessor, Ordered {

    public static final String PLACEHOLDER = "CHANGE_ME_LOCAL_ONLY";

    /** property name -> env var shown in the error message. */
    private static final Map<String, String> GUARDED = Map.of(
            "app.jwt.secret", "JWT_SECRET",
            "spring.datasource.password", "SPRING_DATASOURCE_PASSWORD");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.acceptsProfiles(Profiles.of("prod"))) {
            return;
        }
        GUARDED.forEach((property, envVar) -> {
            String value = environment.getProperty(property);
            if (value == null || value.isBlank() || value.startsWith(PLACEHOLDER)) {
                throw new IllegalStateException("Refusing to start in 'prod': " + envVar
                        + " is missing or still the placeholder " + PLACEHOLDER);
            }
        });
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
