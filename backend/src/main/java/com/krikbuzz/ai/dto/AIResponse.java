package com.krikbuzz.ai.dto;

/**
 * Normalized, vendor-independent AI generation response.
 */
public record AIResponse(
        String provider,
        String text,
        long latencyMs
) {
    public AIResponse {
        if (provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("provider must not be blank");
        }
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("text must not be blank");
        }
        if (latencyMs < 0) {
            throw new IllegalArgumentException("latencyMs must be >= 0");
        }
    }
}
