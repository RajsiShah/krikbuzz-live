package com.krikbuzz.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderUnavailableException;
import com.krikbuzz.ai.service.AIRouterService;
import com.krikbuzz.dto.BallCommittedEvent;
import com.krikbuzz.dto.BallDto;
import com.krikbuzz.dto.ScoreboardDto;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.repository.InningsSummaryRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.service.MatchQueryFacade.BatterStat;
import com.krikbuzz.service.MatchQueryFacade.BowlerStat;
import com.krikbuzz.service.MatchQueryFacade.ExtrasBreakdown;
import com.krikbuzz.service.MatchQueryFacade.InningsSnapshot;
import com.krikbuzz.websocket.MatchEventPublisher;
import com.krikbuzz.websocket.WsEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InningsSummaryServiceTest {

    private MatchRepository matchRepository;
    private MatchQueryFacade matchQueryFacade;
    private InningsSummaryRepository summaryRepository;
    private AIRouterService aiRouterService;
    private MatchEventPublisher eventPublisher;
    private ObjectMapper objectMapper;
    private InningsSummaryService service;

    @BeforeEach
    void setUp() {
        matchRepository = mock(MatchRepository.class);
        matchQueryFacade = mock(MatchQueryFacade.class);
        summaryRepository = mock(InningsSummaryRepository.class);
        aiRouterService = mock(AIRouterService.class);
        eventPublisher = mock(MatchEventPublisher.class);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

        PlatformTransactionManager txManager = new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status) {
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status) {
            }
        };

        service = new InningsSummaryService(
                matchRepository,
                matchQueryFacade,
                summaryRepository,
                aiRouterService,
                eventPublisher,
                objectMapper,
                txManager
        );
    }

    @Test
    void generatesGroundedAiSummaryAndPersistsThreeHighlights() {
        InningsSnapshot snapshot = sampleSnapshot();
        when(summaryRepository.existsByMatchIdAndCycleNumberAndInnings("m1", 1, 1)).thenReturn(false);
        when(matchQueryFacade.loadInningsSnapshot("m1", 1, 1)).thenReturn(snapshot);
        when(aiRouterService.generate(anyString(), any())).thenReturn(new AIResponse(
                "gemini",
                "1. IND posted 142/6 in 20.0 overs.\n2. Rohit smashed 62 off 38 balls.\n3. Bumrah took 3/22 in 4.0 overs.",
                180L
        ));
        when(summaryRepository.insertIfAbsent(any(), eq("m1"), eq(1), eq(1), anyString(), eq("GEMINI"), any()))
                .thenReturn(1);

        boolean inserted = service.generateAndSave("m1", 1, 1);

        assertThat(inserted).isTrue();
        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(summaryRepository).insertIfAbsent(any(), eq("m1"), eq(1), eq(1), jsonCaptor.capture(), eq("GEMINI"), any());
        assertThat(jsonCaptor.getValue()).contains("IND posted 142/6 in 20.0 overs.");
        assertThat(jsonCaptor.getValue()).contains("Rohit smashed 62 off 38 balls.");
        assertThat(jsonCaptor.getValue()).contains("Bumrah took 3/22 in 4.0 overs.");

        ArgumentCaptor<WsEvent> eventCaptor = ArgumentCaptor.forClass(WsEvent.class);
        verify(eventPublisher).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue().type()).isEqualTo("innings_summary");
        assertThat(eventCaptor.getValue().seq()).isNull();
        assertThat(eventCaptor.getValue().provider()).isEqualTo("GEMINI");
    }

    @Test
    void fallsBackWhenAiHallucinatesUngroundedNumber() {
        InningsSnapshot snapshot = sampleSnapshot();
        when(summaryRepository.existsByMatchIdAndCycleNumberAndInnings("m1", 1, 1)).thenReturn(false);
        when(matchQueryFacade.loadInningsSnapshot("m1", 1, 1)).thenReturn(snapshot);
        when(aiRouterService.generate(anyString(), any())).thenReturn(new AIResponse(
                "gemini",
                "IND posted 199/6 in 20.0 overs.\nRohit smashed 62 off 38 balls.\nBumrah took 3/22 in 4.0 overs.",
                120L
        ));
        when(summaryRepository.insertIfAbsent(any(), eq("m1"), eq(1), eq(1), anyString(), eq("FALLBACK"), any()))
                .thenReturn(1);

        boolean inserted = service.generateAndSave("m1", 1, 1);

        assertThat(inserted).isTrue();
        verify(summaryRepository).insertIfAbsent(any(), eq("m1"), eq(1), eq(1), anyString(), eq("FALLBACK"), any());
    }

    @Test
    void fallsBackWhenAiReturnsWrongHighlightCount() {
        InningsSnapshot snapshot = sampleSnapshot();
        when(summaryRepository.existsByMatchIdAndCycleNumberAndInnings("m1", 1, 1)).thenReturn(false);
        when(matchQueryFacade.loadInningsSnapshot("m1", 1, 1)).thenReturn(snapshot);
        when(aiRouterService.generate(anyString(), any())).thenReturn(new AIResponse(
                "groq",
                "Only one highlight line.",
                90L
        ));
        when(summaryRepository.insertIfAbsent(any(), eq("m1"), eq(1), eq(1), anyString(), eq("FALLBACK"), any()))
                .thenReturn(1);

        boolean inserted = service.generateAndSave("m1", 1, 1);

        assertThat(inserted).isTrue();
        verify(summaryRepository).insertIfAbsent(any(), eq("m1"), eq(1), eq(1), anyString(), eq("FALLBACK"), any());
    }

    @Test
    void fallsBackWhenAiProviderUnavailable() {
        InningsSnapshot snapshot = sampleSnapshot();
        when(summaryRepository.existsByMatchIdAndCycleNumberAndInnings("m1", 1, 1)).thenReturn(false);
        when(matchQueryFacade.loadInningsSnapshot("m1", 1, 1)).thenReturn(snapshot);
        when(aiRouterService.generate(anyString(), any()))
                .thenThrow(new AIProviderUnavailableException("All providers down"));
        when(summaryRepository.insertIfAbsent(any(), eq("m1"), eq(1), eq(1), anyString(), eq("FALLBACK"), any()))
                .thenReturn(1);

        boolean inserted = service.generateAndSave("m1", 1, 1);

        assertThat(inserted).isTrue();
        verify(summaryRepository).insertIfAbsent(any(), eq("m1"), eq(1), eq(1), anyString(), eq("FALLBACK"), any());
    }

    @Test
    void skipsWhenSummaryAlreadyExistsOrInsertConflicts() {
        when(summaryRepository.existsByMatchIdAndCycleNumberAndInnings("m1", 1, 1)).thenReturn(true);
        assertThat(service.generateAndSave("m1", 1, 1)).isFalse();
        verifyNoInteractions(aiRouterService, eventPublisher);

        when(summaryRepository.existsByMatchIdAndCycleNumberAndInnings("m1", 1, 2)).thenReturn(false);
        when(matchQueryFacade.loadInningsSnapshot("m1", 1, 2)).thenReturn(sampleSnapshot());
        when(aiRouterService.generate(anyString(), any()))
                .thenThrow(new AIProviderUnavailableException("down"));
        when(summaryRepository.insertIfAbsent(any(), eq("m1"), eq(1), eq(2), anyString(), eq("FALLBACK"), any()))
                .thenReturn(0);

        assertThat(service.generateAndSave("m1", 1, 2)).isFalse();
        verify(eventPublisher, never()).publish(any());
    }

    @Test
    void eventListenerTriggersOnlyOnInningsCompleted() {
        ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
        InningsSummaryEventListener listener = new InningsSummaryEventListener(service, matchRepository, executor);

        BallDto ball = new BallDto(UUID.randomUUID(), "m1", 10L, 1, 2, 4, "A", "B", 1, 0, "NONE", false, null, true, Instant.now());
        ScoreboardDto sb = new ScoreboardDto(1, 10, 0, 0, 10, "1.4", 6.0, 2, null, "LIVE", List.of());

        listener.onBallCommitted(new BallCommittedEvent("m1", 1, 10L, 1, 2, false, false, false, ball, sb));
        verify(executor, never()).execute(any());

        listener.onBallCommitted(new BallCommittedEvent("m1", 1, 10L, 1, 2, true, true, false, ball, sb));
        verify(executor).execute(any(Runnable.class));
    }

    @Test
    void wsEventInningsSummaryRoundTripsWithNullSeqForRedisCompatibility() throws Exception {
        WsEvent event = WsEvent.inningsSummary("demo", 2, 1, List.of("H1", "H2", "H3"), "GEMINI");
        String json = objectMapper.writeValueAsString(event);
        WsEvent decoded = objectMapper.readValue(json, WsEvent.class);

        assertThat(decoded.type()).isEqualTo("innings_summary");
        assertThat(decoded.seq()).isNull();
        assertThat(decoded.matchId()).isEqualTo("demo");
        assertThat(decoded.cycleNumber()).isEqualTo(2);
        assertThat(decoded.innings()).isEqualTo(1);
        assertThat(decoded.highlights()).containsExactly("H1", "H2", "H3");
        assertThat(decoded.provider()).isEqualTo("GEMINI");
    }

    private InningsSnapshot sampleSnapshot() {
        Ball ball = new Ball();
        ball.setExtraType(ExtraType.NONE);
        ball.setRunsOffBat(4);
        ball.setLegal(true);
        ScoreboardDto sb = new ScoreboardDto(1, 142, 6, 8, 120, "20.0", 7.10, 20, null, "INNINGS_BREAK", List.of());
        return new InningsSnapshot(
                "m1",
                "IND",
                "AUS",
                "INNINGS_BREAK",
                1,
                1,
                null,
                sb,
                List.of(ball),
                Map.of("Rohit", new BatterStat("Rohit", 62, 38, 6, 3, true)),
                Map.of("Bumrah", new BowlerStat("Bumrah", 3, 22, 24)),
                new ExtrasBreakdown(8, 4, 2, 1, 1)
        );
    }
}
