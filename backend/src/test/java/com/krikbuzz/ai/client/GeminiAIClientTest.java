package com.krikbuzz.ai.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.ai.config.AIProperties;
import com.krikbuzz.ai.dto.AICallOptions;
import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderCallException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GeminiAIClientTest {

    private static final String FAKE_KEY = "test-secret-gemini-key-xyz";
    private HttpServer server;
    private String baseUrl;
    private final AtomicInteger statusCode = new AtomicInteger(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>("");
    private final AtomicReference<String> capturedApiKeyHeader = new AtomicReference<>();
    private final AtomicInteger delayMs = new AtomicInteger(0);

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            capturedApiKeyHeader.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            int delay = delayMs.get();
            if (delay > 0) {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ignored) {
                }
            }
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(statusCode.get(), bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void parsesValidGeminiResponseAndUsesHeaderForKey() {
        responseBody.set("""
                { "candidates": [ { "content": { "parts": [ { "text": "What a cracking six!" } ] } } ] }
                """);
        GeminiAIClient client = createClient(FAKE_KEY, 1500);

        AIResponse res = client.generate("Describe this shot", AICallOptions.of(0.3, 128, "Be concise."));

        assertThat(res.provider()).isEqualTo("GEMINI");
        assertThat(res.text()).isEqualTo("What a cracking six!");
        assertThat(res.latencyMs()).isGreaterThanOrEqualTo(0L);
        assertThat(capturedApiKeyHeader.get()).isEqualTo(FAKE_KEY);
    }

    @Test
    void rejectsEmptyAndMalformedResponses() {
        GeminiAIClient client = createClient(FAKE_KEY, 1500);

        responseBody.set("");
        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .hasMessageContaining("EMPTY_RESPONSE");

        responseBody.set("{ invalid json");
        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .hasMessageContaining("MALFORMED_RESPONSE");
    }

    @Test
    void classifies429And500AsRetryableWithoutLeakingKey() {
        GeminiAIClient client = createClient(FAKE_KEY, 1500);

        statusCode.set(429);
        responseBody.set("{\"error\":\"rate limited " + FAKE_KEY + "\"}");
        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .satisfies(ex -> {
                    AIProviderCallException callEx = (AIProviderCallException) ex;
                    assertThat(callEx.getCategory()).isEqualTo("RATE_LIMITED");
                    assertThat(callEx.isRetryable()).isTrue();
                    assertThat(callEx.getMessage()).doesNotContain(FAKE_KEY);
                });

        statusCode.set(500);
        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .satisfies(ex -> {
                    AIProviderCallException callEx = (AIProviderCallException) ex;
                    assertThat(callEx.getCategory()).isEqualTo("SERVER_ERROR");
                    assertThat(callEx.isRetryable()).isTrue();
                });
    }

    @Test
    void classifies400AsNonRetryable() {
        GeminiAIClient client = createClient(FAKE_KEY, 1500);
        statusCode.set(400);
        responseBody.set("{\"error\":\"bad request\"}");

        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .satisfies(ex -> {
                    AIProviderCallException callEx = (AIProviderCallException) ex;
                    assertThat(callEx.getCategory()).isEqualTo("CLIENT_ERROR");
                    assertThat(callEx.isRetryable()).isFalse();
                });
    }

    @Test
    void classifies404AsRetryableModelNotFound() {
        GeminiAIClient client = createClient(FAKE_KEY, 1500);
        statusCode.set(404);
        responseBody.set("{\"error\":\"model not found\"}");

        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .satisfies(ex -> {
                    AIProviderCallException callEx = (AIProviderCallException) ex;
                    assertThat(callEx.getCategory()).isEqualTo("MODEL_NOT_FOUND");
                    assertThat(callEx.isRetryable()).isTrue();
                });
    }

    @Test
    void classifiesReadTimeoutAsRetryable() {
        GeminiAIClient client = createClient(FAKE_KEY, 150);
        delayMs.set(500);
        responseBody.set("{}");

        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .satisfies(ex -> {
                    AIProviderCallException callEx = (AIProviderCallException) ex;
                    assertThat(callEx.getCategory()).isEqualTo("TIMEOUT");
                    assertThat(callEx.isRetryable()).isTrue();
                });
    }

    @Test
    void skipsWhenApiKeyMissing() {
        GeminiAIClient client = createClient("", 1500);
        assertThat(client.isAvailable()).isFalse();
        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .hasMessageContaining("NOT_CONFIGURED");
    }

    private GeminiAIClient createClient(String key, int readTimeoutMs) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(1000))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        RestClient restClient = RestClient.builder().requestFactory(factory).build();
        return new GeminiAIClient(
                restClient,
                new ObjectMapper(),
                new AIProperties.GeminiProperties(key, "gemini-2.0-flash"),
                baseUrl
        );
    }
}
