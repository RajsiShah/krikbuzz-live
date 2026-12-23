package com.krikbuzz.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Dedicated bounded async executor for AI innings summary generation.
 * Never uses CallerRunsPolicy so AI calls can never block the simulator or scoring thread.
 */
@Configuration
public class InningsSummaryExecutorConfig {

    private static final Logger log = LoggerFactory.getLogger(InningsSummaryExecutorConfig.class);

    @Bean("inningsSummaryExecutor")
    public ThreadPoolTaskExecutor inningsSummaryExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(20);
        executor.setThreadNamePrefix("innings-summary-");
        executor.setRejectedExecutionHandler((runnable, pool) ->
                log.warn("Innings summary executor queue full; task rejected without blocking scoring thread."));
        executor.initialize();
        return executor;
    }
}
