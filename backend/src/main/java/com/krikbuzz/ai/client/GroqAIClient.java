package com.krikbuzz.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.ai.config.AIProperties;
import com.krikbuzz.ai.dto.AICallOptions;
import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderCallException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fallback AI provider client using Groq's OpenAI-compatible chat completions REST API.
 */
@Component
public class GroqAIClient implements AIProviderClient {

    public static final String PROVIDER_NAME = "GROQ";
    public static final String DEFAULT_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions";
    private static final String GPT_OSS_20B_MODEL = "openai/gpt-oss-20b";
    private static final Logger log = LoggerFactory.getLogger(GroqAIClient.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final AIProperties.GroqProperties properties;
    private final String endpoint;

    @Autowired
    public GroqAIClient(
            @Qualifier("aiRestClient") RestClient restClient,
            ObjectMapper objectMapper,
            AIProperties aiProperties
    ) {
        this(restClient, objectMapper, aiProperties.groq(), DEFAULT_ENDPOINT);
    }

    public GroqAIClient(
            RestClient restClient,
            ObjectMapper objectMapper,
            AIProperties.GroqProperties properties,
            String endpoint
    ) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.endpoint = endpoint;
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
        Map<String, Object> body = buildRequestBody(prompt, options);

        try {
            String rawJson = restClient.post()
                    .uri(endpoint)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", "Bearer " + properties.apiKey())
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
        List<Map<String, String>> messages = new ArrayList<>();
        if (options.systemInstruction() != null) {
            messages.add(Map.of("role", "system", "content", options.systemInstruction()));
        }
        messages.add(Map.of("role", "user", "content", prompt));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", properties.model());
        payload.put("messages", messages);
        payload.put("temperature", options.temperature());
        payload.put("max_tokens", options.maxOutputTokens());
        if (GPT_OSS_20B_MODEL.equalsIgnoreCase(properties.model().trim())) {
            payload.put("reasoning_effort", "low");
        }
        return payload;
    }

    private String parseResponseText(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new AIProviderCallException(PROVIDER_NAME, "EMPTY_RESPONSE", true);
        }
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode choice = root.path("choices").path(0);
            JsonNode contentNode = choice.path("message").path("content");
            if (!contentNode.isTextual() || contentNode.asText().isBlank()) {
                logEmptyResponseDiagnostics(choice, root.path("usage"));
                throw new AIProviderCallException(PROVIDER_NAME, "EMPTY_RESPONSE", true);
            }
            return contentNode.asText().trim();
        } catch (AIProviderCallException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AIProviderCallException(PROVIDER_NAME, "MALFORMED_RESPONSE", true);
        }
    }

    private void logEmptyResponseDiagnostics(JsonNode choice, JsonNode usage) {
        if (!log.isDebugEnabled()) {
            return;
        }
        String finishReason = choice.path("finish_reason").isTextual()
                ? choice.path("finish_reason").asText()
                : "unknown";
        int promptTokens = usage.path("prompt_tokens").asInt(-1);
        int completionTokens = usage.path("completion_tokens").asInt(-1);
        int totalTokens = usage.path("total_tokens").asInt(-1);
        log.debug("Groq returned empty message.content: model={} finish_reason={} prompt_tokens={} completion_tokens={} total_tokens={}",
                properties.model(), finishReason, promptTokens, completionTokens, totalTokens);
    }
}
