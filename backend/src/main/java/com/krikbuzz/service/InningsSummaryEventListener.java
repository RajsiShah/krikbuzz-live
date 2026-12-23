package com.krikbuzz.service;

import com.krikbuzz.dto.BallCommittedEvent;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.repository.MatchRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;
import java.util.concurrent.RejectedExecutionException;

/**
 * Triggers asynchronous innings summary generation strictly AFTER_COMMIT when inningsCompleted is true.
 * Never blocks the ball simulator or scoring transaction.
 */
@Component
public class InningsSummaryEventListener {

    private static final Logger log = LoggerFactory.getLogger(InningsSummaryEventListener.class);

    private final InningsSummaryService summaryService;
    private final MatchRepository matchRepository;
    private final ThreadPoolTaskExecutor summaryExecutor;

    public InningsSummaryEventListener(
            InningsSummaryService summaryService,
            MatchRepository matchRepository,
            @Qualifier("inningsSummaryExecutor") ThreadPoolTaskExecutor summaryExecutor
    ) {
        this.summaryService = summaryService;
        this.matchRepository = matchRepository;
        this.summaryExecutor = summaryExecutor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBallCommitted(BallCommittedEvent event) {
        if (!event.inningsCompleted()) {
            return;
        }
        dispatchAsync(event.matchId(), event.cycleNumber(), event.innings());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverCompletedInningsOnStartup() {
        try {
            List<Match> matches = matchRepository.findAll();
            for (Match match : matches) {
                if (match.getStatus() == MatchStatus.INNINGS_BREAK) {
                    dispatchAsync(match.getId(), match.getCurrentCycle(), 1);
                } else if (match.getStatus() == MatchStatus.COMPLETED) {
                    dispatchAsync(match.getId(), match.getCurrentCycle(), 1);
                    dispatchAsync(match.getId(), match.getCurrentCycle(), 2);
                }
            }
        } catch (RuntimeException ex) {
            log.warn("Innings summary startup recovery check failed: {}", ex.getMessage());
        }
    }

    private void dispatchAsync(String matchId, int cycleNumber, int innings) {
        try {
            summaryExecutor.execute(() -> {
                try {
                    summaryService.generateAndSave(matchId, cycleNumber, innings);
                } catch (RuntimeException ex) {
                    log.warn("Async innings summary generation failed for matchId={} cycle={} innings={}: {}",
                            matchId, cycleNumber, innings, ex.getMessage());
                }
            });
        } catch (RejectedExecutionException ex) {
            log.warn("Innings summary executor rejected task for matchId={} cycle={} innings={}",
                    matchId, cycleNumber, innings);
        }
    }
}
