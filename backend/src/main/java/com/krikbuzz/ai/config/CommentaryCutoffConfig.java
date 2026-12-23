package com.krikbuzz.ai.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * Resolves and validates the stable commentary recovery cutoff timestamp at startup.
 * - Invalid ISO-8601 format fails fast in ALL profiles.
 * - Missing/blank cutoff fails fast in the 'prod' profile when commentary is enabled.
 */
@Configuration
@EnableConfigurationProperties(CommentaryProperties.class)
public class CommentaryCutoffConfig {

    private static final Logger log = LoggerFactory.getLogger(CommentaryCutoffConfig.class);

    @Bean("commentaryCutoffInstant")
    public Instant commentaryCutoffInstant(CommentaryProperties properties, Environment environment) {
        return resolveCutoff(properties, environment.acceptsProfiles(Profiles.of("prod")));
    }

    public static Instant resolveCutoff(CommentaryProperties properties, boolean isProd) {
        if (!properties.enabled()) {
            return Instant.EPOCH;
        }

        String raw = properties.cutoffTimestamp();
        if (!raw.isBlank()) {
            try {
                Instant parsed = Instant.parse(raw);
                log.info("Commentary recovery cutoff configured: {}", parsed);
                return parsed;
            } catch (DateTimeParseException ex) {
                throw new IllegalStateException(
                        "Invalid APP_COMMENTARY_CUTOFF_TIMESTAMP '" + raw
                                + "'. Expected ISO-8601 UTC instant (e.g. 2026-12-22T06:40:00Z).", ex);
            }
        }

        if (isProd) {
            throw new IllegalStateException(
                    "APP_COMMENTARY_CUTOFF_TIMESTAMP must be configured when commentary is enabled in production.");
        }

        Instant devStartupCutoff = Instant.now();
        log.warn("APP_COMMENTARY_CUTOFF_TIMESTAMP is unset (non-prod profile). "
                + "Using startup timestamp {} once for this run; configure it explicitly for crash-safe recovery.",
                devStartupCutoff);
        return devStartupCutoff;
    }
}
