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
import java.util.List;
import java.util.Map;

/**
 * Primary AI provider client using Google's official Gemini REST API.
 * Uses the x-goog-api-key header so API keys never appear in request URLs.
 */
@Component
public class GeminiAIClient implements AIProviderClient {

    public static final String PROVIDER_NAME = "GEMINI";
    public static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final AIProperties.GeminiProperties properties;
    private final String baseUrl;

    @Autowired
    public GeminiAIClient(
            @Qualifier("aiRestClient") RestClient restClient,
            ObjectMapper objectMapper,
            AIProperties aiProperties
    ) {
        this(restClient, objectMapper, aiProperties.gemini(), DEFAULT_BASE_URL);
    }

    public GeminiAIClient(
            RestClient restClient,
            ObjectMapper objectMapper,
            AIProperties.GeminiProperties properties,
            String baseUrl
    ) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.baseUrl = baseUrl;
    }

    @Override
    public String providerName() {
        return PROVIDER_NAME;
    }

    @Override
    public boolean isAvailable() {
        return !properties.apiKey().isBlank() && !properties.model().isBlank();
    }

    @Override
    public AIResponse generate(String prompt, AICallOptions options) {
        if (!isAvailable()) {
            throw new AIProviderCallException(PROVIDER_NAME, "NOT_CONFIGURED", true);
        }

        long startNanos = System.nanoTime();
        String uri = baseUrl + "/v1beta/models/" + properties.model() + ":generateContent";
        Map<String, Object> body = buildRequestBody(prompt, options);

        try {
            String rawJson = restClient.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("x-goog-api-key", properties.apiKey())
                    .body(body)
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

    private Map<String, Object> buildRequestBody(String prompt, AICallOptions options) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (options.systemInstruction() != null) {
            payload.put("system_instruction", Map.of(
                    "parts", List.of(Map.of("text", options.systemInstruction()))
            ));
        }
        payload.put("contents", List.of(
                Map.of("parts", List.of(Map.of("text", prompt)))
        ));
        payload.put("generationConfig", Map.of(
                "temperature", options.temperature(),
                "maxOutputTokens", options.maxOutputTokens()
        ));
        return payload;
    }

    private String parseResponseText(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new AIProviderCallException(PROVIDER_NAME, "EMPTY_RESPONSE", true);
        }
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
            if (!textNode.isTextual() || textNode.asText().isBlank()) {
                throw new AIProviderCallException(PROVIDER_NAME, "EMPTY_RESPONSE", true);
            }
            return textNode.asText().trim();
        } catch (AIProviderCallException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AIProviderCallException(PROVIDER_NAME, "MALFORMED_RESPONSE", true);
        }
    }
}
