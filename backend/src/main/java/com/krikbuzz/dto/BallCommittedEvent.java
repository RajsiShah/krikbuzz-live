package com.krikbuzz.dto;

/**
 * Domain event published strictly AFTER_COMMIT whenever a new ball is persisted.
 * Phase 5 (WebSocket), Phase 6 (Predictions), and Phase 9 (AI Commentary) subscribe to this.
 */
public record BallCommittedEvent(
        String matchId,
        int cycleNumber,
        long seq,
        int innings,
        int overNumber,
        boolean overCompleted,
        boolean inningsCompleted,
        boolean matchCompleted,
        BallDto ball,
        ScoreboardDto scoreboard
) {
}
