package com.krikbuzz.ai.service;

import com.krikbuzz.ai.client.AIProviderClient;
import com.krikbuzz.ai.dto.AICallOptions;
import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderCallException;
import com.krikbuzz.ai.exception.AIProviderUnavailableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AIRouterServiceTest {

    @Mock private AIProviderClient gemini;
    @Mock private AIProviderClient groq;
    @Mock private AIProviderClient ollama;

    private AIRouterService router() {
        lenient().when(gemini.providerName()).thenReturn("GEMINI");
        lenient().when(groq.providerName()).thenReturn("GROQ");
        lenient().when(ollama.providerName()).thenReturn("OLLAMA");
        return new AIRouterService(List.of(gemini, groq, ollama));
    }

    @Test
    void returnsGeminiAndNeverCallsFallbackWhenPrimarySucceeds() {
        when(gemini.isAvailable()).thenReturn(true);
        when(gemini.generate(eq("hi"), any())).thenReturn(new AIResponse("GEMINI", "Hello!", 42L));

        AIResponse res = router().generate("hi");

        assertThat(res.provider()).isEqualTo("GEMINI");
        assertThat(res.text()).isEqualTo("Hello!");
        assertThat(res.latencyMs()).isEqualTo(42L);
        verify(groq, never()).generate(any(), any());
        verify(ollama, never()).generate(any(), any());
    }

    @Test
    void fallsBackToGroqOn429And500AndTimeoutAndModelNotFound() {
        for (String category : List.of("RATE_LIMITED", "SERVER_ERROR", "TIMEOUT", "MODEL_NOT_FOUND")) {
            when(gemini.isAvailable()).thenReturn(true);
            when(groq.isAvailable()).thenReturn(true);
            doThrow(new AIProviderCallException("GEMINI", category, true))
                    .when(gemini).generate(any(), any());
            doReturn(new AIResponse("GROQ", "Fallback OK", 25L))
                    .when(groq).generate(any(), any());

            AIResponse res = router().generate("prompt");
            assertThat(res.provider()).isEqualTo("GROQ");
            assertThat(res.text()).isEqualTo("Fallback OK");
        }
        verify(ollama, never()).generate(any(), any());
    }

    @Test
    void skipsGeminiWhenKeyMissingAndUsesGroq() {
        when(gemini.isAvailable()).thenReturn(false);
        when(groq.isAvailable()).thenReturn(true);
        when(groq.generate(any(), any())).thenReturn(new AIResponse("GROQ", "From Groq", 15L));

        AIResponse res = router().generate("prompt");
        assertThat(res.provider()).isEqualTo("GROQ");
        verify(gemini, never()).generate(any(), any());
    }

    @Test
    void stopsImmediatelyOnNonRetryableClientError() {
        when(gemini.isAvailable()).thenReturn(true);
        when(gemini.generate(any(), any()))
                .thenThrow(new AIProviderCallException("GEMINI", "CLIENT_ERROR", false));

        assertThatThrownBy(() -> router().generate("bad"))
                .isInstanceOf(AIProviderUnavailableException.class);
        verify(groq, never()).generate(any(), any());
    }

    @Test
    void throwsTypedExceptionWhenNoProvidersConfiguredOrAllFail() {
        when(gemini.isAvailable()).thenReturn(false);
        when(groq.isAvailable()).thenReturn(false);
        when(ollama.isAvailable()).thenReturn(false);

        assertThatThrownBy(() -> router().generate("prompt"))
                .isInstanceOf(AIProviderUnavailableException.class);

        when(gemini.isAvailable()).thenReturn(true);
        when(groq.isAvailable()).thenReturn(true);
        when(gemini.generate(any(), any())).thenThrow(new AIProviderCallException("GEMINI", "RATE_LIMITED", true));
        when(groq.generate(any(), any())).thenThrow(new AIProviderCallException("GROQ", "SERVER_ERROR", true));

        assertThatThrownBy(() -> router().generate("prompt"))
                .isInstanceOf(AIProviderUnavailableException.class);
        verify(gemini, times(1)).generate(any(), any());
        verify(groq, times(1)).generate(any(), any());
        verify(ollama, never()).generate(any(), any());
    }

    @Test
    void usesOllamaOnlyWhenEnabledAndEarlierProvidersFail() {
        when(gemini.isAvailable()).thenReturn(false);
        when(groq.isAvailable()).thenReturn(false);
        when(ollama.isAvailable()).thenReturn(true);
        when(ollama.generate(any(), any())).thenReturn(new AIResponse("OLLAMA", "Local OK", 90L));

        AIResponse res = router().generate("prompt");
        assertThat(res.provider()).isEqualTo("OLLAMA");
    }

    @Test
    void validatesBlankPromptAndInvalidOptions() {
        assertThatThrownBy(() -> router().generate("  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AICallOptions(3.0, 100, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AICallOptions(0.5, 0, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AICallOptions(0.5, 100, null, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
