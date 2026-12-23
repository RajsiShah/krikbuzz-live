package com.krikbuzz.ai.client;

import com.krikbuzz.ai.exception.AIProviderCallException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

/**
 * Classifies HTTP and transport errors into sanitized, secret-free failure categories.
 */
final class AIErrorClassifier {

    private AIErrorClassifier() {
    }

    static AIProviderCallException fromHttpStatus(String provider, RestClientResponseException ex) {
        int code = ex.getStatusCode().value();
        if (code == 429) {
            return new AIProviderCallException(provider, "RATE_LIMITED", true);
        }
        if (code == 401 || code == 403) {
            return new AIProviderCallException(provider, "AUTH_ERROR", true);
        }
        if (code == 404) {
            return new AIProviderCallException(provider, "MODEL_NOT_FOUND", true);
        }
        if (code >= 500) {
            return new AIProviderCallException(provider, "SERVER_ERROR", true);
        }
        // 400 and other non-auth 4xx errors are caller/schema issues — do not blindly retry.
        return new AIProviderCallException(provider, "CLIENT_ERROR", false);
    }

    static AIProviderCallException fromTransportError(String provider, ResourceAccessException ex) {
        Throwable cause = ex.getCause();
        while (cause != null) {
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return new AIProviderCallException(provider, "TIMEOUT", true);
            }
            cause = cause.getCause();
        }
        return new AIProviderCallException(provider, "CONNECTION_ERROR", true);
    }
}
