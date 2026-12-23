package com.krikbuzz.dto;

import java.util.UUID;

/**
 * Public leaderboard entry. Never exposes email, password hash, JWT, or private user fields.
 */
public record LeaderboardEntryDto(
        int rank,
        UUID userId,
        String name,
        int totalPoints,
        int predictionsScored,
        int exactHits,
        int adjacentHits,
        double accuracyPct
) {
}
