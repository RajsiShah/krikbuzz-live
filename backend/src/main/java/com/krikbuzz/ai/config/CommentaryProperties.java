package com.krikbuzz.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for asynchronous AI ball commentary, cutoff protection, and recovery sweep.
 */
@ConfigurationProperties(prefix = "app.commentary")
public record CommentaryProperties(
        boolean enabled,
        String cutoffTimestamp,
        long recoveryIntervalMs,
        int recoveryBatchSize
) {
    public CommentaryProperties {
        if (recoveryIntervalMs <= 0) {
            recoveryIntervalMs = 30_000L;
        }
        if (recoveryBatchSize <= 0) {
            recoveryBatchSize = 100;
        }
        cutoffTimestamp = cutoffTimestamp != null ? cutoffTimestamp.trim() : "";
    }
}
