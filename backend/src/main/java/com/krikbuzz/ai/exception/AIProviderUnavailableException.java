package com.krikbuzz.ai.exception;

/**
 * Thrown when no configured AI provider could successfully fulfill a generation request.
 * Never exposes API keys, authorization headers, raw prompts, or unfiltered vendor payloads.
 */
public class AIProviderUnavailableException extends RuntimeException {

    public AIProviderUnavailableException(String message) {
        super(message);
    }
}
