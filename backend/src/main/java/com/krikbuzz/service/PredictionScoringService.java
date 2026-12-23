package com.krikbuzz.service;

import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.Prediction;
import com.krikbuzz.entity.PredictionBucket;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.PredictionRepository;
import com.krikbuzz.repository.UserMatchScoreRepository;
import com.krikbuzz.websocket.MatchEventPublisher;
import com.krikbuzz.websocket.WsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

/**
 * Exactly-once prediction scoring engine.
 * Combines conditional UPDATE (... WHERE scored = false) with atomic user_match_scores upsert
 * in the same transaction so duplicate events or concurrent runs can never double-award points.
 */
@Service
public class PredictionScoringService {

    public static final int EXACT_POINTS = 10;
    public static final int ADJACENT_POINTS = 3;
    public static final int OPPOSITE_POINTS = 0;

    private static final Logger log = LoggerFactory.getLogger(PredictionScoringService.class);

    private final BallRepository ballRepository;
    private final PredictionRepository predictionRepository;
    private final UserMatchScoreRepository userMatchScoreRepository;
    private final MatchEventPublisher eventPublisher;
    private final TransactionTemplate requiresNewTx;

    public PredictionScoringService(
            BallRepository ballRepository,
            PredictionRepository predictionRepository,
            UserMatchScoreRepository userMatchScoreRepository,
            MatchEventPublisher eventPublisher,
            PlatformTransactionManager transactionManager
    ) {
        this.ballRepository = ballRepository;
        this.predictionRepository = predictionRepository;
        this.userMatchScoreRepository = userMatchScoreRepository;
        this.eventPublisher = eventPublisher;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public static PredictionBucket bucketForRuns(int runs) {
        if (runs <= 5) {
            return PredictionBucket.BUCKET_0_5;
        }
        if (runs <= 10) {
            return PredictionBucket.BUCKET_6_10;
        }
        return PredictionBucket.BUCKET_11_PLUS;
    }

    public static int calculatePoints(PredictionBucket predicted, int actualRuns) {
        PredictionBucket actual = bucketForRuns(actualRuns);
        int diff = Math.abs(predicted.ordinal() - actual.ordinal());
        return switch (diff) {
            case 0 -> EXACT_POINTS;
            case 1 -> ADJACENT_POINTS;
            default -> OPPOSITE_POINTS;
        };
    }

    public int scoreCompletedOver(String matchId, int cycleNumber, int innings, int overNumber) {
        Integer result = requiresNewTx.execute(status -> {
            List<Ball> overBalls = ballRepository
                    .findByMatchIdAndCycleNumberAndInningsAndOverNumberOrderBySeqAsc(
                            matchId, cycleNumber, innings, overNumber);

            long legalDeliveries = overBalls.stream().filter(Ball::isLegal).count();
            if (legalDeliveries < 6) {
                // Never score incomplete overs.
                return 0;
            }

            List<Prediction> pending = predictionRepository
                    .findByMatchIdAndCycleNumberAndInningsAndOverNumberAndScoredFalse(
                            matchId, cycleNumber, innings, overNumber);
            if (pending.isEmpty()) {
                return 0;
            }

            int actualRuns = ScoringEngine.calculateOverRuns(overBalls);
            Instant now = Instant.now();
            int newlyScoredCount = 0;

            for (Prediction prediction : pending) {
                int points = calculatePoints(prediction.getBucket(), actualRuns);
                int updated = predictionRepository.markScoredIfUnscored(prediction.getId(), actualRuns, points, now);
                if (updated == 1) {
                    int exactHit = (points == EXACT_POINTS) ? 1 : 0;
                    userMatchScoreRepository.upsertScoreIncrement(
                            matchId,
                            prediction.getUser().getId(),
                            points,
                            exactHit,
                            now
                    );
                    newlyScoredCount++;
                }
            }

            if (newlyScoredCount > 0) {
                log.info("Scored {} prediction(s) for matchId={} cycle={} innings={} over={} actualRuns={}",
                        newlyScoredCount, matchId, cycleNumber, innings, overNumber, actualRuns);
                publishLeaderboardUpdatedAfterCommit(matchId, innings, overNumber);
            }

            return newlyScoredCount;
        });
        return result != null ? result : 0;
    }

    /**
     * Crash/restart recovery: finds any unscored predictions belonging to completed overs
     * (6+ legal deliveries) and scores them using the exact same idempotent logic.
     */
    public int recoverUnscoredCompletedOvers() {
        List<Object[]> completedOvers = predictionRepository.findCompletedOversWithUnscoredPredictions();
        int totalRecovered = 0;
        for (Object[] row : completedOvers) {
            String matchId = (String) row[0];
            int cycleNumber = ((Number) row[1]).intValue();
            int innings = ((Number) row[2]).intValue();
            int overNumber = ((Number) row[3]).intValue();
            try {
                totalRecovered += scoreCompletedOver(matchId, cycleNumber, innings, overNumber);
            } catch (RuntimeException ex) {
                log.warn("Failed recovering predictions for matchId={} cycle={} innings={} over={}: {}",
                        matchId, cycleNumber, innings, overNumber, ex.getMessage());
            }
        }
        return totalRecovered;
    }

    private void publishLeaderboardUpdatedAfterCommit(String matchId, int innings, int completedOver) {
        WsEvent event = WsEvent.leaderboardUpdated(matchId, innings, completedOver);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    eventPublisher.publish(event);
                }
            });
        } else {
            eventPublisher.publish(event);
        }
    }
}
