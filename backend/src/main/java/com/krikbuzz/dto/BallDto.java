package com.krikbuzz.dto;

import com.krikbuzz.entity.Ball;

import java.time.Instant;
import java.util.UUID;

public record BallDto(
        UUID id,
        String matchId,
        long seq,
        int innings,
        int over,
        int ballInOver,
        String batsman,
        String bowler,
        int runsOffBat,
        int extraRuns,
        String extraType,
        boolean isWicket,
        String wicketType,
        boolean isLegal,
        Instant timestamp
) {
    public static BallDto from(Ball ball) {
        return new BallDto(
                ball.getId(),
                ball.getMatch().getId(),
                ball.getSeq(),
                ball.getInnings(),
                ball.getOverNumber(),
                ball.getBallInOver(),
                ball.getBatsman(),
                ball.getBowler(),
                ball.getRunsOffBat(),
                ball.getExtraRuns(),
                ball.getExtraType().name(),
                ball.isWicket(),
                ball.getWicketType(),
                ball.isLegal(),
                ball.getCreatedAt()
        );
    }
}
