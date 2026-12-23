package com.krikbuzz.service;

import com.krikbuzz.exception.RateLimitExceededException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe sliding-window in-memory rate limiter: max 5 messages per 10 seconds per user.
 * Registered via RateLimiterConfig when app.realtime.broker=local.
 */
public class InMemoryRateLimiter implements RateLimiterService {

    public static final int DEFAULT_MAX_MESSAGES = 5;
    public static final Duration DEFAULT_WINDOW = Duration.ofSeconds(10);
    private static final int CLEANUP_THRESHOLD = 1000;

    private final int maxMessages;
    private final Duration window;
    private final Clock clock;
    private final ConcurrentHashMap<UUID, Deque<Instant>> buckets = new ConcurrentHashMap<>();

    public InMemoryRateLimiter() {
        this(DEFAULT_MAX_MESSAGES, DEFAULT_WINDOW, Clock.systemUTC());
    }

    public InMemoryRateLimiter(int maxMessages, Duration window, Clock clock) {
        this.maxMessages = maxMessages;
        this.window = window;
        this.clock = clock;
    }

    @Override
    public void checkAndConsume(UUID userId) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(window);

        if (buckets.size() > CLEANUP_THRESHOLD) {
            pruneStaleEntries(cutoff);
        }

        Deque<Instant> timestamps = buckets.computeIfAbsent(userId, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxMessages) {
                Instant oldest = timestamps.peekFirst();
                long millisUntilReset = Duration.between(now, oldest.plus(window)).toMillis();
                long retryAfterSeconds = Math.max(1L, (millisUntilReset + 999L) / 1000L);
                throw new RateLimitExceededException(
                        "Rate limit exceeded: maximum " + maxMessages + " messages per "
                                + window.toSeconds() + " seconds.",
                        retryAfterSeconds
                );
            }
            timestamps.addLast(now);
        }
    }

    private void pruneStaleEntries(Instant cutoff) {
        buckets.entrySet().removeIf(entry -> {
            Deque<Instant> q = entry.getValue();
            synchronized (q) {
                while (!q.isEmpty() && !q.peekFirst().isAfter(cutoff)) {
                    q.pollFirst();
                }
                return q.isEmpty();
            }
        });
    }
}
