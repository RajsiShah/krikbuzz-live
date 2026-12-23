package com.krikbuzz.dto;

public record SimulateDeliveryResponse(
        String type,
        long seq,
        String matchId,
        BallDto ball,
        ScoreboardDto scoreboard
) {
}
