package com.krikbuzz.websocket;

import com.krikbuzz.dto.BallCommittedEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publishes committed ball events to connected WebSocket clients strictly AFTER_COMMIT.
 * Never broadcasts rolled-back transactions and never recalculates cricket scores.
 */
@Component
public class BallEventBroadcastListener {

    private final MatchEventPublisher eventPublisher;

    public BallEventBroadcastListener(MatchEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBallCommitted(BallCommittedEvent event) {
        eventPublisher.publish(WsEvent.ball(
                event.matchId(),
                event.seq(),
                event.ball(),
                event.scoreboard()
        ));
    }
}
