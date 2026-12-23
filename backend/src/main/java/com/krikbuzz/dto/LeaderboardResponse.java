package com.krikbuzz.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LeaderboardResponse(
        String matchId,
        List<LeaderboardEntryDto> leaderboard,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
