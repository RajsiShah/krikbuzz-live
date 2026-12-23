package com.krikbuzz.websocket;

import com.krikbuzz.dto.BallCommittedEvent;
import com.krikbuzz.service.PredictionScoringService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Triggers idempotent prediction scoring after an over completes (AFTER_COMMIT)
 * and recovers any completed overs left unscored across restarts.
 */
@Component
public class PredictionScoringListener {

    private static final Logger log = LoggerFactory.getLogger(PredictionScoringListener.class);

    private final PredictionScoringService scoringService;

    public PredictionScoringListener(PredictionScoringService scoringService) {
        this.scoringService = scoringService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBallCommitted(BallCommittedEvent event) {
        if (!event.overCompleted()) {
            return;
        }
        try {
            scoringService.scoreCompletedOver(
                    event.matchId(),
                    event.cycleNumber(),
                    event.innings(),
                    event.overNumber()
            );
        } catch (RuntimeException ex) {
            log.error("Prediction scoring failed for matchId={} cycle={} innings={} over={}",
                    event.matchId(), event.cycleNumber(), event.innings(), event.overNumber(), ex);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        try {
            int recovered = scoringService.recoverUnscoredCompletedOvers();
            if (recovered > 0) {
                log.info("Recovered {} unscored prediction(s) for already-completed overs.", recovered);
            }
        } catch (RuntimeException ex) {
            log.warn("Prediction recovery check failed on startup: {}", ex.getMessage());
        }
    }
}
