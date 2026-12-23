package com.krikbuzz.service;

import java.util.UUID;

/**
 * Abstraction for per-user chat rate limiting (5 messages per 10 seconds).
 * Phase 7 uses InMemoryRateLimiter; Phase 12 G1 can swap in RedisRateLimiter.
 */
public interface RateLimiterService {

    void checkAndConsume(UUID userId);
}
