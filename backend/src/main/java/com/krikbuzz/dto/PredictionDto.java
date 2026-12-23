package com.krikbuzz.dto;

import com.krikbuzz.entity.Prediction;

import java.time.Instant;
import java.util.UUID;

public record PredictionDto(
        UUID id,
        String matchId,
        int cycleNumber,
        int innings,
        int over,
        String bucket,
        Integer actualRuns,
        Integer pointsAwarded,
        boolean scored,
        Instant createdAt,
        Instant scoredAt
) {
    public static PredictionDto from(Prediction p) {
        return new PredictionDto(
                p.getId(),
                p.getMatch().getId(),
                p.getCycleNumber(),
                p.getInnings(),
                p.getOverNumber(),
                p.getBucket().getValue(),
                p.getActualRuns(),
                p.getPointsAwarded(),
                p.isScored(),
                p.getCreatedAt(),
                p.getScoredAt()
        );
    }
}
