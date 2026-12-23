package com.krikbuzz.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Always-live demo match simulator. Generates >= 1 delivery every 3 seconds in a continuous loop.
 * Uses PostgreSQL advisory locking inside BallService so duplicate instances cannot conflict.
 */
@Service
@ConditionalOnProperty(name = "app.simulator.enabled", havingValue = "true", matchIfMissing = true)
public class BallSimulatorService {

    private static final Logger log = LoggerFactory.getLogger(BallSimulatorService.class);

    private final BallService ballService;
    private final String matchId;

    public BallSimulatorService(
            BallService ballService,
            @Value("${app.simulator.match-id:demo}") String matchId
    ) {
        this.ballService = ballService;
        this.matchId = matchId;
    }

    @Scheduled(fixedDelayString = "${app.simulator.interval-ms:3000}", initialDelay = 2000)
    public void tick() {
        try {
            ballService.simulateTickIfLeader(matchId).ifPresent(response ->
                    log.debug("Simulated ball matchId={} seq={} score={}/{} ({})",
                            response.matchId(),
                            response.seq(),
                            response.scoreboard().totalRuns(),
                            response.scoreboard().wickets(),
                            response.scoreboard().overs())
            );
        } catch (Exception ex) {
            log.warn("Simulator tick failed for matchId={}: {}", matchId, ex.getMessage());
        }
    }
}
