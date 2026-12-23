package com.krikbuzz.service;

import com.krikbuzz.config.CommentaryExecutorConfig.CommentaryTask;
import com.krikbuzz.dto.BallCommittedEvent;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Dispatches async AI commentary after a ball commits without ever blocking the simulator thread.
 */
@Component
@ConditionalOnProperty(name = "app.commentary.enabled", havingValue = "true", matchIfMissing = true)
public class CommentaryEventListener {

    private final CommentaryService commentaryService;
    private final ThreadPoolTaskExecutor commentaryAiExecutor;

    public CommentaryEventListener(
            CommentaryService commentaryService,
            @Qualifier("commentaryAiExecutor") ThreadPoolTaskExecutor commentaryAiExecutor
    ) {
        this.commentaryService = commentaryService;
        this.commentaryAiExecutor = commentaryAiExecutor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBallCommitted(BallCommittedEvent event) {
        CommentaryTask task = new CommentaryTask(
                event,
                () -> commentaryService.generateAndSave(event.ball()),
                () -> commentaryService.saveDeterministicFallback(event.ball())
        );
        commentaryAiExecutor.execute(task);
    }
}
