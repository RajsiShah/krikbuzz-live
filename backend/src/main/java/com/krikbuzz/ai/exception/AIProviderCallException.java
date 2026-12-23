package com.krikbuzz.ai.exception;

/**
 * Internal sanitized exception raised by a single AIProviderClient attempt.
 */
public class AIProviderCallException extends RuntimeException {

    private final String provider;
    private final String category;
    private final boolean retryable;

    public AIProviderCallException(String provider, String category, boolean retryable) {
        super("AI provider call failed: provider=" + provider + ", category=" + category);
        this.provider = provider;
        this.category = category;
        this.retryable = retryable;
    }

    public String getProvider() {
        return provider;
    }

    public String getCategory() {
        return category;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
