package com.krikbuzz.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderUnavailableException;
import com.krikbuzz.ai.service.AIRouterService;
import com.krikbuzz.exception.ModerationRejectedException;
import com.krikbuzz.exception.ModerationUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModerationServiceTest {

    @Mock private AIRouterService aiRouterService;
    private ModerationService moderationService;

    @BeforeEach
    void setUp() {
        moderationService = new ModerationService(new ProfanityFilter(), aiRouterService, new ObjectMapper());
    }

    @Test
    void blocksProfanityWithoutCallingAi() {
        assertThatThrownBy(() -> moderationService.moderateOrThrow("You idiot"))
                .isInstanceOf(ModerationRejectedException.class);
        verify(aiRouterService, never()).generate(any(), any());
    }

    @Test
    void approvesCleanMessageAndReturnsProvider() {
        when(aiRouterService.generate(any(), any()))
                .thenReturn(new AIResponse("GEMINI", "{\"allowed\": true}", 30L));

        assertThat(moderationService.moderateOrThrow("What a six!")).isEqualTo("GEMINI");
    }

    @Test
    void parsesMarkdownWrappedRejectionVerdict() {
        when(aiRouterService.generate(any(), any()))
                .thenReturn(new AIResponse("GROQ", "```json\n{\"allowed\": false, \"reason\": \"harassment\"}\n```", 20L));

        assertThatThrownBy(() -> moderationService.moderateOrThrow("hostile text"))
                .isInstanceOf(ModerationRejectedException.class);
    }

    @Test
    void failsClosedWhenAiUnavailableOrMalformed() {
        doThrow(new AIProviderUnavailableException("down"))
                .when(aiRouterService).generate(any(), any());
        assertThatThrownBy(() -> moderationService.moderateOrThrow("normal text"))
                .isInstanceOf(ModerationUnavailableException.class);

        doReturn(new AIResponse("GEMINI", "not json at all", 10L))
                .when(aiRouterService).generate(any(), any());
        assertThatThrownBy(() -> moderationService.moderateOrThrow("normal text"))
                .isInstanceOf(ModerationUnavailableException.class);

        doReturn(new AIResponse("GEMINI", "{\"ok\": true}", 10L))
                .when(aiRouterService).generate(any(), any());
        assertThatThrownBy(() -> moderationService.moderateOrThrow("normal text"))
                .isInstanceOf(ModerationUnavailableException.class);
    }
}
