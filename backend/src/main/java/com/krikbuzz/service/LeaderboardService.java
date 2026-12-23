package com.krikbuzz.service;

import com.krikbuzz.dto.LeaderboardEntryDto;
import com.krikbuzz.dto.LeaderboardResponse;
import com.krikbuzz.exception.ResourceNotFoundException;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.repository.PredictionRepository;
import com.krikbuzz.repository.UserMatchScoreRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class LeaderboardService {

    private final MatchRepository matchRepository;
    private final UserMatchScoreRepository scoreRepository;
    private final PredictionRepository predictionRepository;

    public LeaderboardService(
            MatchRepository matchRepository,
            UserMatchScoreRepository scoreRepository,
            PredictionRepository predictionRepository
    ) {
        this.matchRepository = matchRepository;
        this.scoreRepository = scoreRepository;
        this.predictionRepository = predictionRepository;
    }

    public static double calculateExactAccuracy(int exactHits, int predictionsScored) {
        if (predictionsScored <= 0) {
            return 0.0;
        }
        return BigDecimal.valueOf((exactHits * 100.0) / predictionsScored)
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    @Transactional(readOnly = true)
    public LeaderboardResponse getMatchLeaderboard(String matchId, int page, int size) {
        PredictionService.validatePagination(page, size);
        if (!matchRepository.existsById(matchId)) {
            throw new ResourceNotFoundException("Match not found: " + matchId);
        }

        Page<Object[]> scorePage = scoreRepository.findMatchLeaderboardPage(matchId, PageRequest.of(page, size));
        Map<UUID, Integer> adjacentHitsMap = toCountMap(predictionRepository.countAdjacentHitsByMatch(matchId));
        return toLeaderboardResponse(matchId, scorePage, adjacentHitsMap);
    }

    @Transactional(readOnly = true)
    public LeaderboardResponse getGlobalLeaderboard(int page, int size) {
        PredictionService.validatePagination(page, size);
        Page<Object[]> scorePage = scoreRepository.findGlobalLeaderboardPage(PageRequest.of(page, size));
        Map<UUID, Integer> adjacentHitsMap = toCountMap(predictionRepository.countAdjacentHitsGlobal());
        return toLeaderboardResponse(null, scorePage, adjacentHitsMap);
    }

    private LeaderboardResponse toLeaderboardResponse(
            String matchId,
            Page<Object[]> page,
            Map<UUID, Integer> adjacentHitsMap
    ) {
        List<Object[]> rows = page.getContent();
        List<LeaderboardEntryDto> entries = new ArrayList<>(rows.size());
        int startRank = page.getNumber() * page.getSize() + 1;

        for (int i = 0; i < rows.size(); i++) {
            Object[] row = rows.get(i);
            UUID userId = (UUID) row[0];
            String name = (String) row[1];
            int totalPoints = ((Number) row[2]).intValue();
            int predictionsScored = ((Number) row[3]).intValue();
            int exactHits = ((Number) row[4]).intValue();
            int adjacentHits = adjacentHitsMap.getOrDefault(userId, 0);

            entries.add(new LeaderboardEntryDto(
                    startRank + i,
                    userId,
                    name,
                    totalPoints,
                    predictionsScored,
                    exactHits,
                    adjacentHits,
                    calculateExactAccuracy(exactHits, predictionsScored)
            ));
        }

        return new LeaderboardResponse(
                matchId,
                entries,
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }

    private Map<UUID, Integer> toCountMap(List<Object[]> rows) {
        Map<UUID, Integer> map = new HashMap<>();
        for (Object[] row : rows) {
            UUID userId = (UUID) row[0];
            int count = ((Number) row[1]).intValue();
            map.put(userId, count);
        }
        return map;
    }
}
