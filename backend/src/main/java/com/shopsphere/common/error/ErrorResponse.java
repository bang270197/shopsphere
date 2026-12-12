package com.shopsphere.common.error;

import java.util.Map;

/** Typed error body returned by every failing endpoint: {@code { code, message, details }}. */
public record ErrorResponse(String code, String message, Map<String, Object> details) {

    public ErrorResponse {
        details = details == null ? Map.of() : Map.copyOf(details);
    }

    public static ErrorResponse of(String code, String message) {
        return new ErrorResponse(code, message, Map.of());
    }
}
