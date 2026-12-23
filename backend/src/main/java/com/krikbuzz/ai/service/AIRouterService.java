package com.krikbuzz.ai.service;

import com.krikbuzz.ai.client.AIProviderClient;
import com.krikbuzz.ai.client.GeminiAIClient;
import com.krikbuzz.ai.client.GroqAIClient;
import com.krikbuzz.ai.client.OllamaAIClient;
import com.krikbuzz.ai.dto.AICallOptions;
import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderCallException;
import com.krikbuzz.ai.exception.AIProviderUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Central AI orchestrator enforcing provider priority:
 * 1. Gemini (primary) -> 2. Groq (fallback) -> 3. Ollama (only when enabled).
 * Never logs API keys, authorization headers, raw prompts, or raw vendor payloads.
 */
@Service
public class AIRouterService {

    private static final Logger log = LoggerFactory.getLogger(AIRouterService.class);

    private final List<AIProviderClient> orderedProviders;

    @Autowired
    public AIRouterService(
            GeminiAIClient geminiClient,
            GroqAIClient groqClient,
            OllamaAIClient ollamaClient
    ) {
        this(List.of(geminiClient, groqClient, ollamaClient));
    }

    public AIRouterService(List<AIProviderClient> orderedProviders) {
        this.orderedProviders = List.copyOf(orderedProviders);
    }

    public AIResponse generate(String prompt) {
        return generate(prompt, AICallOptions.defaults());
    }

    public AIResponse generate(String prompt, AICallOptions options) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("AI prompt must not be blank.");
        }
        AICallOptions effectiveOptions = options != null ? options : AICallOptions.defaults();

        int attempted = 0;
        for (AIProviderClient provider : orderedProviders) {
            if (!provider.isAvailable()) {
                log.debug("AI provider skipped: provider={} reason=NOT_CONFIGURED_OR_DISABLED",
                        provider.providerName());
                continue;
            }

            attempted++;
            long startNanos = System.nanoTime();
            try {
                AIResponse response = provider.generate(prompt, effectiveOptions);
                log.info("AI call succeeded: provider={} latencyMs={}",
                        response.provider(), response.latencyMs());
                return response;
            } catch (AIProviderCallException ex) {
                long latencyMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
                log.warn("AI call failed: provider={} category={} retryable={} latencyMs={}",
                        ex.getProvider(), ex.getCategory(), ex.isRetryable(), latencyMs);
                if (!ex.isRetryable()) {
                    throw new AIProviderUnavailableException(
                            "AI request rejected by provider " + ex.getProvider() + " (" + ex.getCategory() + ").");
                }
            }
        }

        if (attempted == 0) {
            throw new AIProviderUnavailableException("No AI providers are configured or enabled.");
        }
        throw new AIProviderUnavailableException("All configured AI providers are currently unavailable.");
    }
}
