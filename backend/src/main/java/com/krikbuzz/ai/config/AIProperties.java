package com.krikbuzz.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed configuration properties for AI providers and bounded HTTP timeouts.
 * Missing API keys are intentionally allowed so startup never fails without keys.
 */
@ConfigurationProperties(prefix = "app.ai")
public record AIProperties(
        TimeoutProperties timeout,
        GeminiProperties gemini,
        GroqProperties groq,
        OllamaProperties ollama
) {
    public AIProperties {
        timeout = timeout != null ? timeout : new TimeoutProperties(2000, 6000);
        gemini = gemini != null ? gemini : new GeminiProperties("", "gemini-2.0-flash");
        groq = groq != null ? groq : new GroqProperties("", "llama-3.1-8b-instant");
        ollama = ollama != null ? ollama : new OllamaProperties(false, "http://localhost:11434", "");
    }

    public record TimeoutProperties(int connectMs, int readMs) {
        public TimeoutProperties {
            if (connectMs <= 0) {
                connectMs = 2000;
            }
            if (readMs <= 0) {
                readMs = 6000;
            }
        }
    }

    public record GeminiProperties(String apiKey, String model) {
        public GeminiProperties {
            apiKey = apiKey != null ? apiKey.trim() : "";
            model = (model != null && !model.isBlank()) ? model.trim() : "gemini-2.0-flash";
        }
    }

    public record GroqProperties(String apiKey, String model) {
        public GroqProperties {
            apiKey = apiKey != null ? apiKey.trim() : "";
            model = (model != null && !model.isBlank()) ? model.trim() : "llama-3.1-8b-instant";
        }
    }

    public record OllamaProperties(boolean enabled, String baseUrl, String model) {
        public OllamaProperties {
            baseUrl = (baseUrl != null && !baseUrl.isBlank()) ? baseUrl.trim() : "http://localhost:11434";
            model = model != null ? model.trim() : "";
        }
    }
}
