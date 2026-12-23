package com.krikbuzz.dto;

import com.krikbuzz.entity.InningsSummary;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record InningsSummaryDto(
        UUID id,
        String matchId,
        int cycleNumber,
        int innings,
        List<String> highlights,
        String provider,
        Instant createdAt
) {
    public static InningsSummaryDto from(InningsSummary summary) {
        return new InningsSummaryDto(
                summary.getId(),
                summary.getMatch().getId(),
                summary.getCycleNumber(),
                summary.getInnings(),
                summary.getHighlights(),
                summary.getProvider(),
                summary.getCreatedAt()
        );
    }
}
