package com.krikbuzz.ai.dto;

/**
 * Immutable, vendor-agnostic options for AI text generation calls.
 */
public record AICallOptions(
        double temperature,
        int maxOutputTokens,
        String systemInstruction,
        Integer readTimeoutMs
) {
    public static final double DEFAULT_TEMPERATURE = 0.2;
    public static final int DEFAULT_MAX_OUTPUT_TOKENS = 256;

    public AICallOptions {
        if (Double.isNaN(temperature) || temperature < 0.0 || temperature > 2.0) {
            throw new IllegalArgumentException("temperature must be between 0.0 and 2.0");
        }
        if (maxOutputTokens < 1 || maxOutputTokens > 4096) {
            throw new IllegalArgumentException("maxOutputTokens must be between 1 and 4096");
        }
        if (readTimeoutMs != null && (readTimeoutMs < 100 || readTimeoutMs > 60_000)) {
            throw new IllegalArgumentException("readTimeoutMs must be between 100 and 60000");
        }
        if (systemInstruction != null && systemInstruction.isBlank()) {
            systemInstruction = null;
        }
    }

    public static AICallOptions defaults() {
        return new AICallOptions(DEFAULT_TEMPERATURE, DEFAULT_MAX_OUTPUT_TOKENS, null, null);
    }

    public static AICallOptions of(double temperature, int maxOutputTokens, String systemInstruction) {
        return new AICallOptions(temperature, maxOutputTokens, systemInstruction, null);
    }
}
