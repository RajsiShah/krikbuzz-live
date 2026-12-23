package com.krikbuzz.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.ai.config.AIProperties;
import com.krikbuzz.ai.dto.AICallOptions;
import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderCallException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Optional local development AI provider using Ollama's HTTP /api/generate endpoint.
 * Disabled by default (OLLAMA_ENABLED=false) and never blocks application startup.
 */
@Component
public class OllamaAIClient implements AIProviderClient {

    public static final String PROVIDER_NAME = "OLLAMA";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final AIProperties.OllamaProperties properties;

    @Autowired
    public OllamaAIClient(
            @Qualifier("aiRestClient") RestClient restClient,
            ObjectMapper objectMapper,
            AIProperties aiProperties
    ) {
        this(restClient, objectMapper, aiProperties.ollama());
    }

    public OllamaAIClient(
            RestClient restClient,
            ObjectMapper objectMapper,
            AIProperties.OllamaProperties properties
    ) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    public String providerName() {
        return PROVIDER_NAME;
    }

    @Override
    public boolean isAvailable() {
        return properties.enabled() && !properties.model().isBlank();
    }

    @Override
    public AIResponse generate(String prompt, AICallOptions options) {
        if (!isAvailable()) {
            throw new AIProviderCallException(PROVIDER_NAME, "NOT_CONFIGURED", true);
        }

        long startNanos = System.nanoTime();
        String uri = properties.baseUrl().replaceAll("/+$", "") + "/api/generate";

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", properties.model());
        payload.put("prompt", prompt);
        payload.put("stream", false);
        if (options.systemInstruction() != null) {
            payload.put("system", options.systemInstruction());
        }
        payload.put("options", Map.of(
                "temperature", options.temperature(),
                "num_predict", options.maxOutputTokens()
        ));

        try {
            String rawJson = restClient.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            String text = parseResponseText(rawJson);
            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000L;
            return new AIResponse(PROVIDER_NAME, text, Math.max(0L, latencyMs));
        } catch (RestClientResponseException ex) {
            throw AIErrorClassifier.fromHttpStatus(PROVIDER_NAME, ex);
        } catch (ResourceAccessException ex) {
            throw AIErrorClassifier.fromTransportError(PROVIDER_NAME, ex);
        }
    }

    private String parseResponseText(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new AIProviderCallException(PROVIDER_NAME, "EMPTY_RESPONSE", true);
        }
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode responseNode = root.path("response");
            if (!responseNode.isTextual() || responseNode.asText().isBlank()) {
                throw new AIProviderCallException(PROVIDER_NAME, "EMPTY_RESPONSE", true);
            }
            return responseNode.asText().trim();
        } catch (AIProviderCallException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AIProviderCallException(PROVIDER_NAME, "MALFORMED_RESPONSE", true);
        }
    }
}
