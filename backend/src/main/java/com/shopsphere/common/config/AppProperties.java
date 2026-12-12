package com.shopsphere.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Application settings bound from environment variables (see repo-root .env.example). */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors) {

    public record Jwt(String secret, int expirationMinutes) {
    }

    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }
}
