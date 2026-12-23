package com.krikbuzz.service;

import com.krikbuzz.exception.RateLimitExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Distributed sliding-window rate limiter backed by Redis sorted sets and an atomic Lua script.
 * Registered via RateLimiterConfig when app.realtime.broker=redis with isolated key prefixes.
 */
public class RedisRateLimiter implements RateLimiterService {

    public static final String CHAT_KEY_PREFIX = "krikbuzz:rl:chat:";
    public static final String ASK_KEY_PREFIX = "krikbuzz:rl:ask:";

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimiter.class);

    /**
     * Atomic sliding-window check & record script.
     * KEYS[1] = per-user sorted set key
     * ARGV[1] = nowMs
     * ARGV[2] = windowMs
     * ARGV[3] = maxRequests
     * ARGV[4] = unique member id
     * Returns {1, 0} when allowed, or {0, retryAfterMs} when rate-limited.
     */
    private static final DefaultRedisScript<List> SLIDING_WINDOW_SCRIPT;

    static {
        SLIDING_WINDOW_SCRIPT = new DefaultRedisScript<>();
        SLIDING_WINDOW_SCRIPT.setResultType(List.class);
        SLIDING_WINDOW_SCRIPT.setScriptText("""
                local key = KEYS[1]
                local now = tonumber(ARGV[1])
                local window = tonumber(ARGV[2])
                local limit = tonumber(ARGV[3])
                local member = ARGV[4]
                local cutoff = now - window

                redis.call('ZREMRANGEBYSCORE', key, '-inf', cutoff)
                local count = redis.call('ZCARD', key)

                if count >= limit then
                    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
                    local oldestScore = tonumber(oldest[2]) or now
                    local retryAfterMs = (oldestScore + window) - now
                    if retryAfterMs < 1 then
                        retryAfterMs = 1
                    end
                    return {0, retryAfterMs}
                end

                redis.call('ZADD', key, now, member)
                redis.call('PEXPIRE', key, window)
                return {1, 0}
                """);
    }

    private final StringRedisTemplate redisTemplate;
    private final String keyPrefix;
    private final int maxRequests;
    private final Duration window;
    private final Clock clock;

    public RedisRateLimiter(
            StringRedisTemplate redisTemplate,
            String keyPrefix,
            int maxRequests,
            Duration window,
            Clock clock
    ) {
        this.redisTemplate = redisTemplate;
        this.keyPrefix = keyPrefix;
        this.maxRequests = maxRequests;
        this.window = window;
        this.clock = clock;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void checkAndConsume(UUID userId) {
        String key = keyPrefix + userId;
        long nowMs = clock.millis();
        long windowMs = window.toMillis();
        String member = nowMs + ":" + UUID.randomUUID();

        List<Object> result;
        try {
            result = redisTemplate.execute(
                    SLIDING_WINDOW_SCRIPT,
                    List.of(key),
                    String.valueOf(nowMs),
                    String.valueOf(windowMs),
                    String.valueOf(maxRequests),
                    member
            );
        } catch (RuntimeException ex) {
            log.warn("Redis rate limiter unavailable for prefix={}; allowing request safely: {}",
                    keyPrefix, ex.getMessage());
            return;
        }

        if (result == null || result.size() < 2) {
            log.warn("Redis rate limiter returned unexpected result for prefix={}; allowing request safely.",
                    keyPrefix);
            return;
        }

        long allowed = toLong(result.get(0));
        if (allowed == 0L) {
            long retryAfterMs = Math.max(1L, toLong(result.get(1)));
            long retryAfterSeconds = Math.max(1L, (retryAfterMs + 999L) / 1000L);
            throw new RateLimitExceededException(
                    "Rate limit exceeded: maximum " + maxRequests + " requests per "
                            + window.toSeconds() + " seconds.",
                    retryAfterSeconds
            );
        }
    }

    private long toLong(Object value) {
        if (value instanceof Number num) {
            return num.longValue();
        }
        return Long.parseLong(String.valueOf(value));
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public int getMaxRequests() {
        return maxRequests;
    }

    public Duration getWindow() {
        return window;
    }
}
