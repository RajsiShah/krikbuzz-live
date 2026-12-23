package com.krikbuzz.dto;

import java.util.List;

public record ScoreboardDto(
        int innings,
        int totalRuns,
        int wickets,
        int extras,
        int legalBalls,
        String overs,
        double runRate,
        int currentOver,
        Integer targetRuns,
        String status,
        List<BallDto> recentBalls
) {
}
