package com.krikbuzz.service;

import com.krikbuzz.ai.dto.AICallOptions;
import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderUnavailableException;
import com.krikbuzz.ai.service.AIRouterService;
import com.krikbuzz.dto.BallDto;
import com.krikbuzz.repository.CommentaryRepository;
import com.krikbuzz.websocket.MatchEventPublisher;
import com.krikbuzz.websocket.WsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

/**
 * Generates and persists exactly one grounded commentary record per ball.
 * - AI calls run strictly OUTSIDE any DB transaction.
 * - Atomic INSERT ... ON CONFLICT (ball_id) DO NOTHING guarantees 1 row and 1 WS broadcast.
 */
@Service
public class CommentaryService {

    public static final String FALLBACK_PROVIDER = "FALLBACK";
    private static final int MAX_COMMENTARY_LENGTH = 240;

    private static final String SYSTEM_INSTRUCTION = """
            You are a concise, energetic cricket commentator.
            Write EXACTLY ONE short sentence describing the delivery using ONLY the ball data provided.
            Do NOT invent match totals, player records, career stats, or events not in the ball data.
            Do not wrap your response in quotes.
            """;

    private static final AICallOptions COMMENTARY_OPTIONS =
            AICallOptions.of(0.5, 256, SYSTEM_INSTRUCTION);

    private static final Logger log = LoggerFactory.getLogger(CommentaryService.class);

    private final AIRouterService aiRouterService;
    private final CommentaryRepository commentaryRepository;
    private final MatchEventPublisher eventPublisher;
    private final TransactionTemplate txTemplate;

    public CommentaryService(
            AIRouterService aiRouterService,
            CommentaryRepository commentaryRepository,
            MatchEventPublisher eventPublisher,
            PlatformTransactionManager transactionManager
    ) {
        this.aiRouterService = aiRouterService;
        this.commentaryRepository = commentaryRepository;
        this.eventPublisher = eventPublisher;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Generates AI commentary (with deterministic fallback if AI unavailable) and persists idempotently.
     * Returns true if this call inserted the commentary row; false if it already existed.
     */
    public boolean generateAndSave(BallDto ball) {
        if (commentaryRepository.existsByBallId(ball.id())) {
            return false;
        }

        String text;
        String provider;
        try {
            AIResponse response = aiRouterService.generate(buildBallPrompt(ball), COMMENTARY_OPTIONS);
            text = normalizeSingleLine(response.text());
            if (text.isBlank()) {
                text = buildDeterministicFallback(ball);
                provider = FALLBACK_PROVIDER;
            } else {
                provider = response.provider();
            }
        } catch (AIProviderUnavailableException ex) {
            log.debug("AI unavailable for commentary ballId={} seq={}; using deterministic fallback.",
                    ball.id(), ball.seq());
            text = buildDeterministicFallback(ball);
            provider = FALLBACK_PROVIDER;
        }

        return saveIfAbsentAndBroadcast(ball, text, provider);
    }

    /**
     * Fast path used by the fallback executor and scheduled recovery sweep (zero HTTP calls).
     */
    public boolean saveDeterministicFallback(BallDto ball) {
        if (commentaryRepository.existsByBallId(ball.id())) {
            return false;
        }
        return saveIfAbsentAndBroadcast(ball, buildDeterministicFallback(ball), FALLBACK_PROVIDER);
    }

    private boolean saveIfAbsentAndBroadcast(BallDto ball, String text, String provider) {
        Boolean inserted = txTemplate.execute(status -> {
            int rows = commentaryRepository.insertIfAbsent(
                    UUID.randomUUID(),
                    ball.id(),
                    ball.matchId(),
                    ball.seq(),
                    text,
                    provider,
                    Instant.now()
            );
            if (rows == 1) {
                WsEvent event = WsEvent.commentary(ball.matchId(), ball.id(), ball.seq(), text);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        eventPublisher.publish(event);
                    }
                });
                return true;
            }
            return false;
        });
        return Boolean.TRUE.equals(inserted);
    }

    public static String buildBallPrompt(BallDto ball) {
        return "Over " + ball.over() + "." + ball.ballInOver()
                + ", Bowler: " + ball.bowler()
                + ", Batsman: " + ball.batsman()
                + ", RunsOffBat: " + ball.runsOffBat()
                + ", ExtraRuns: " + ball.extraRuns()
                + ", ExtraType: " + ball.extraType()
                + ", IsWicket: " + ball.isWicket()
                + (ball.wicketType() != null ? ", WicketType: " + ball.wicketType() : "");
    }

    public static String buildDeterministicFallback(BallDto ball) {
        String prefix = ball.over() + "." + ball.ballInOver() + " " + ball.bowler() + " to " + ball.batsman() + ": ";
        if (ball.isWicket()) {
            String how = ball.wicketType() != null ? ball.wicketType().toLowerCase() : "out";
            return prefix + "WICKET! Dismissed (" + how + ").";
        }
        return switch (ball.extraType()) {
            case "WIDE" -> prefix + "Wide ball, " + ball.extraRuns() + " extra run(s) added.";
            case "NO_BALL" -> prefix + "No-ball! " + (ball.runsOffBat() + ball.extraRuns()) + " run(s) added.";
            case "BYE" -> prefix + ball.extraRuns() + " bye run(s) taken.";
            case "LEG_BYE" -> prefix + ball.extraRuns() + " leg-bye run(s) taken.";
            default -> switch (ball.runsOffBat()) {
                case 0 -> prefix + "Dot ball, tight line from the bowler.";
                case 1 -> prefix + "Pushed away for a single.";
                case 2 -> prefix + "Good running, 2 runs taken.";
                case 3 -> prefix + "Well placed into the gap for 3 runs.";
                case 4 -> prefix + "FOUR! Cracked to the boundary.";
                case 6 -> prefix + "SIX! Launched high over the ropes!";
                default -> prefix + ball.runsOffBat() + " runs scored.";
            };
        };
    }

    private String normalizeSingleLine(String raw) {
        if (raw == null) {
            return "";
        }
        String single = raw.replaceAll("\\s+", " ").trim();
        if (single.length() >= 2 && single.startsWith("\"") && single.endsWith("\"")) {
            single = single.substring(1, single.length() - 1).trim();
        }
        if (single.length() > MAX_COMMENTARY_LENGTH) {
            single = single.substring(0, MAX_COMMENTARY_LENGTH - 3).trim() + "...";
        }
        return single;
    }
}
