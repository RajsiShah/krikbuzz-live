package com.krikbuzz.dto;

public record MatchDto(
        String id,
        String title,
        String teamA,
        String teamB,
        String status,
        int totalOversLimit,
        int currentCycle,
        int currentInnings,
        Integer targetRuns,
        long lastSeq,
        ScoreboardDto scoreboard
) {
}
