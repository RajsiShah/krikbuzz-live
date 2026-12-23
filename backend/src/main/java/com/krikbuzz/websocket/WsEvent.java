package com.krikbuzz.websocket;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.krikbuzz.dto.BallDto;
import com.krikbuzz.dto.ChatMessageDto;
import com.krikbuzz.dto.ScoreboardDto;

import java.util.List;
import java.util.UUID;

/**
 * Typed WebSocket event envelope.
 * IMPORTANT: Non-ball async events (commentary, innings_summary) deliberately keep `seq = null`
 * so SubscriptionRegistry never drops them against lastSentSeq.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WsEvent(
        String type,
        String matchId,
        Long seq,
        Long lastSeq,
        BallDto ball,
        ScoreboardDto scoreboard,
        Integer innings,
        Integer completedOver,
        ChatMessageDto message,
        UUID ballId,
        Long ballSeq,
        String text,
        Integer cycleNumber,
        List<String> highlights,
        String provider
) {
    public static WsEvent ball(String matchId, long seq, BallDto ball, ScoreboardDto scoreboard) {
        return new WsEvent("ball", matchId, seq, null, ball, scoreboard, null, null, null, null, null, null, null, null, null);
    }

    public static WsEvent syncComplete(String matchId, long lastSeq) {
        return new WsEvent("sync_complete", matchId, null, lastSeq, null, null, null, null, null, null, null, null, null, null, null);
    }

    public static WsEvent leaderboardUpdated(String matchId, int innings, int completedOver) {
        return new WsEvent("leaderboard_updated", matchId, null, null, null, null, innings, completedOver, null, null, null, null, null, null, null);
    }

    public static WsEvent chat(String matchId, ChatMessageDto message) {
        return new WsEvent("chat", matchId, null, null, null, null, null, null, message, null, null, null, null, null, null);
    }

    public static WsEvent commentary(String matchId, UUID ballId, long ballSeq, String text) {
        return new WsEvent("commentary", matchId, null, null, null, null, null, null, null, ballId, ballSeq, text, null, null, null);
    }

    public static WsEvent inningsSummary(
            String matchId,
            int cycleNumber,
            int innings,
            List<String> highlights,
            String provider
    ) {
        return new WsEvent("innings_summary", matchId, null, null, null, null, innings, null, null, null, null, null, cycleNumber, highlights, provider);
    }
}
