package com.krikbuzz.service;

import com.krikbuzz.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryRateLimiterTest {

    @Test
    void allowsFiveMessagesInTenSecondsAndRejectsSixthUntilWindowMoves() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-22T06:00:00Z"));
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(5, Duration.ofSeconds(10), clock);
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();

        for (int i = 0; i < 5; i++) {
            limiter.checkAndConsume(userA);
        }

        // 6th message within 10s -> rejected with Retry-After >= 1
        assertThatThrownBy(() -> limiter.checkAndConsume(userA))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(ex -> assertThat(((RateLimitExceededException) ex).getRetryAfterSeconds()).isGreaterThanOrEqualTo(1L));

        // Different user is completely unaffected
        limiter.checkAndConsume(userB);

        // Advance past 10s window -> userA can post again
        clock.advance(Duration.ofSeconds(11));
        limiter.checkAndConsume(userA);
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant start) {
            this.current = start;
        }

        void advance(Duration d) {
            this.current = this.current.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
