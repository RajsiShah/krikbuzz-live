package com.krikbuzz.service;

import com.krikbuzz.exception.RateLimitExceededException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisRateLimiterTest {

    private StringRedisTemplate redisTemplate;
    private Clock fixedClock;

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        fixedClock = Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);
    }

    @Test
    @SuppressWarnings("unchecked")
    void allowsRequestAndUsesIsolatedKeyPrefix() {
        UUID userId = UUID.randomUUID();
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("krikbuzz:rl:chat:" + userId)),
                anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(1L, 0L));

        RedisRateLimiter limiter = new RedisRateLimiter(
                redisTemplate, RedisRateLimiter.CHAT_KEY_PREFIX, 5, Duration.ofSeconds(10), fixedClock);

        assertThatCode(() -> limiter.checkAndConsume(userId)).doesNotThrowAnyException();

        verify(redisTemplate).execute(
                any(RedisScript.class),
                eq(List.of("krikbuzz:rl:chat:" + userId)),
                eq(String.valueOf(fixedClock.millis())),
                eq("10000"),
                eq("5"),
                anyString()
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void throwsRateLimitExceededWithCeilRetryAfterSeconds() {
        UUID userId = UUID.randomUUID();
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("krikbuzz:rl:ask:" + userId)),
                anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(0L, 2100L));

        RedisRateLimiter limiter = new RedisRateLimiter(
                redisTemplate, RedisRateLimiter.ASK_KEY_PREFIX, 10, Duration.ofSeconds(60), fixedClock);

        assertThatThrownBy(() -> limiter.checkAndConsume(userId))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(ex -> assertThat(((RateLimitExceededException) ex).getRetryAfterSeconds()).isEqualTo(3L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void failsOpenSafelyWhenRedisThrowsOrReturnsNull() {
        UUID userId = UUID.randomUUID();
        RedisRateLimiter limiter = new RedisRateLimiter(
                redisTemplate, RedisRateLimiter.CHAT_KEY_PREFIX, 5, Duration.ofSeconds(10), fixedClock);

        when(redisTemplate.execute(any(RedisScript.class), any(List.class),
                anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("Redis down"))
                .thenReturn(null);

        assertThatCode(() -> limiter.checkAndConsume(userId)).doesNotThrowAnyException();
        assertThatCode(() -> limiter.checkAndConsume(userId)).doesNotThrowAnyException();
    }
}
