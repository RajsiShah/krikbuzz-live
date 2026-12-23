package com.krikbuzz.config;

import com.krikbuzz.dto.BallCommittedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.RejectedExecutionHandler;

/**
 * Dual bounded executors for asynchronous commentary:
 * - commentaryAiExecutor (2/2/50): calls AIRouterService outside DB transactions.
 * - commentaryFallbackExecutor (1/1/200): fast deterministic FALLBACK persistence on AI queue overflow.
 * Never uses CallerRunsPolicy and never silently drops committed balls.
 */
@Configuration
public class CommentaryExecutorConfig {

    private static final Logger log = LoggerFactory.getLogger(CommentaryExecutorConfig.class);

    public static final class CommentaryTask implements Runnable {
        private final BallCommittedEvent event;
        private final Runnable aiWork;
        private final Runnable fallbackWork;

        public CommentaryTask(BallCommittedEvent event, Runnable aiWork, Runnable fallbackWork) {
            this.event = event;
            this.aiWork = aiWork;
            this.fallbackWork = fallbackWork;
        }

        public BallCommittedEvent getEvent() {
            return event;
        }

        public Runnable getFallbackWork() {
            return fallbackWork;
        }

        @Override
        public void run() {
            aiWork.run();
        }
    }

    @Bean("commentaryFallbackExecutor")
    public ThreadPoolTaskExecutor commentaryFallbackExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("comm-fallback-");
        executor.setRejectedExecutionHandler((runnable, pool) -> {
            if (runnable instanceof CommentaryTask task) {
                BallCommittedEvent ev = task.getEvent();
                log.warn("Commentary fallback queue full; scheduled recovery sweep will backfill. "
                                + "matchId={} ballId={} seq={} reason=FALLBACK_QUEUE_FULL",
                        ev.matchId(), ev.ball().id(), ev.seq());
            } else {
                log.warn("Commentary fallback queue full; scheduled recovery sweep will backfill. "
                        + "reason=FALLBACK_QUEUE_FULL");
            }
        });
        executor.initialize();
        return executor;
    }

    @Bean("commentaryAiExecutor")
    public ThreadPoolTaskExecutor commentaryAiExecutor(
            @Qualifier("commentaryFallbackExecutor") ThreadPoolTaskExecutor fallbackExecutor
    ) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("comm-ai-");
        RejectedExecutionHandler fallbackRedirect = (runnable, pool) -> {
            if (runnable instanceof CommentaryTask task) {
                BallCommittedEvent ev = task.getEvent();
                log.warn("Commentary AI queue full; redirecting to fallback executor. "
                                + "matchId={} ballId={} seq={} reason=AI_QUEUE_FULL",
                        ev.matchId(), ev.ball().id(), ev.seq());
                try {
                    fallbackExecutor.execute(task.getFallbackWork());
                } catch (RejectedExecutionException ex) {
                    log.warn("Commentary fallback queue full; scheduled recovery sweep will backfill. "
                                    + "matchId={} ballId={} seq={} reason=FALLBACK_QUEUE_FULL",
                            ev.matchId(), ev.ball().id(), ev.seq());
                }
            } else {
                log.warn("Commentary AI queue full; non-task runnable rejected.");
            }
        };
        executor.setRejectedExecutionHandler(fallbackRedirect);
        executor.initialize();
        return executor;
    }
}
