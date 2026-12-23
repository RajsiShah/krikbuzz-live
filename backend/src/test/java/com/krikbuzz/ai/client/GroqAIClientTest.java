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

class GroqAIClientTest {

    private static final String FAKE_KEY = "test-secret-groq-key-abc";
    private HttpServer server;
    private String endpoint;
    private final AtomicInteger statusCode = new AtomicInteger(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>("");
    private final AtomicReference<String> capturedAuthHeader = new AtomicReference<>();
    private final AtomicReference<String> capturedRequestBody = new AtomicReference<>();

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            capturedAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            capturedRequestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(statusCode.get(), bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/openai/v1/chat/completions";
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void parsesValidGroqResponseAndSendsBearerAuth() {
        responseBody.set("""
                { "choices": [ { "message": { "content": "Clean strike past mid-off!" } } ] }
                """);
        GroqAIClient client = createClient(FAKE_KEY, endpoint);

        AIResponse res = client.generate("Describe shot", AICallOptions.defaults());

        assertThat(res.provider()).isEqualTo("GROQ");
        assertThat(res.text()).isEqualTo("Clean strike past mid-off!");
        assertThat(capturedAuthHeader.get()).isEqualTo("Bearer " + FAKE_KEY);
    }

    @Test
    void handlesEmptyMalformed429And500Safely() {
        GroqAIClient client = createClient(FAKE_KEY, endpoint);

        responseBody.set("");
        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .hasMessageContaining("EMPTY_RESPONSE");

        responseBody.set("{bad-json");
        assertThatThrownBy(() -> client.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .hasMessageContaining("MALFORMED_RESPONSE");

        statusCode.set(429);
        responseBody.set("{\"error\":\"rate limit\"}");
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
    void handlesConnectionFailureAndMissingKey() {
        GroqAIClient unreachable = createClient(FAKE_KEY, "http://127.0.0.1:1/unreachable");
        assertThatThrownBy(() -> unreachable.generate("p", AICallOptions.defaults()))
                .isInstanceOf(AIProviderCallException.class)
                .satisfies(ex -> assertThat(((AIProviderCallException) ex).isRetryable()).isTrue());

        GroqAIClient missingKey = createClient("", endpoint);
        assertThat(missingKey.isAvailable()).isFalse();
    }

    @Test
    void sendsReasoningEffortLowOnlyForGptOss20bAndHandlesEmptyContentWithUsage() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        responseBody.set("""
                { "choices": [ { "finish_reason": "stop", "message": { "content": "Great shot!" } } ] }
                """);

        GroqAIClient gptOss = createClient(FAKE_KEY, endpoint, "openai/gpt-oss-20b");
        AIResponse res = gptOss.generate("Describe", AICallOptions.of(0.5, 256, "Be concise."));
        assertThat(res.text()).isEqualTo("Great shot!");
        var gptPayload = mapper.readTree(capturedRequestBody.get());
        assertThat(gptPayload.path("reasoning_effort").asText()).isEqualTo("low");
        assertThat(gptPayload.path("max_tokens").asInt()).isEqualTo(256);

        GroqAIClient other = createClient(FAKE_KEY, endpoint, "qwen/qwen3.8-27b");
        other.generate("Describe", AICallOptions.of(0.5, 256, "Be concise."));
        var otherPayload = mapper.readTree(capturedRequestBody.get());
        assertThat(otherPayload.has("reasoning_effort")).isFalse();
        assertThat(otherPayload.path("max_tokens").asInt()).isEqualTo(256);

        responseBody.set("""
                {
                  "choices": [ { "finish_reason": "length", "message": { "content": "" } } ],
                  "usage": { "prompt_tokens": 50, "completion_tokens": 64, "total_tokens": 114 }
                }
                """);
        assertThatThrownBy(() -> gptOss.generate("Describe", AICallOptions.of(0.5, 256, "Be concise.")))
                .isInstanceOf(AIProviderCallException.class)
                .satisfies(ex -> {
                    AIProviderCallException callEx = (AIProviderCallException) ex;
                    assertThat(callEx.getCategory()).isEqualTo("EMPTY_RESPONSE");
                    assertThat(callEx.isRetryable()).isTrue();
                });
    }

    private GroqAIClient createClient(String key, String url) {
        return createClient(key, url, "llama-3.1-8b-instant");
    }

    private GroqAIClient createClient(String key, String url, String model) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(500))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(1000));
        RestClient restClient = RestClient.builder().requestFactory(factory).build();
        return new GroqAIClient(
                restClient,
                new ObjectMapper(),
                new AIProperties.GroqProperties(key, model),
                url
        );
    }
}
