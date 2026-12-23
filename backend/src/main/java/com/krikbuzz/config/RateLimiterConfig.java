package com.krikbuzz.config;

import com.krikbuzz.service.InMemoryRateLimiter;
import com.krikbuzz.service.RateLimiterService;
import com.krikbuzz.service.RedisRateLimiter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.time.Duration;

/**
 * Separate, isolated rate limiter instances in both broker modes:
 * - chatRateLimiter (@Primary): 5 messages per 10 seconds per user.
 * - askRateLimiter (dedicated): 10 Ask the Match requests per 60 seconds per user.
 */
@Configuration
public class RateLimiterConfig {

    private static final int CHAT_MAX_REQUESTS = 5;
    private static final Duration CHAT_WINDOW = Duration.ofSeconds(10);
    private static final int ASK_MAX_REQUESTS = 10;
    private static final Duration ASK_WINDOW = Duration.ofSeconds(60);

    @Bean("chatRateLimiter")
    @Primary
    @ConditionalOnProperty(name = "app.realtime.broker", havingValue = "local", matchIfMissing = true)
    public RateLimiterService localChatRateLimiter() {
        return new InMemoryRateLimiter(CHAT_MAX_REQUESTS, CHAT_WINDOW, Clock.systemUTC());
    }

    @Bean("askRateLimiter")
    @ConditionalOnProperty(name = "app.realtime.broker", havingValue = "local", matchIfMissing = true)
    public RateLimiterService localAskRateLimiter() {
        return new InMemoryRateLimiter(ASK_MAX_REQUESTS, ASK_WINDOW, Clock.systemUTC());
    }

    @Bean("chatRateLimiter")
    @Primary
    @ConditionalOnProperty(name = "app.realtime.broker", havingValue = "redis")
    public RateLimiterService redisChatRateLimiter(StringRedisTemplate redisTemplate) {
        return new RedisRateLimiter(
                redisTemplate,
                RedisRateLimiter.CHAT_KEY_PREFIX,
                CHAT_MAX_REQUESTS,
                CHAT_WINDOW,
                Clock.systemUTC()
        );
    }

    @Bean("askRateLimiter")
    @ConditionalOnProperty(name = "app.realtime.broker", havingValue = "redis")
    public RateLimiterService redisAskRateLimiter(StringRedisTemplate redisTemplate) {
        return new RedisRateLimiter(
                redisTemplate,
                RedisRateLimiter.ASK_KEY_PREFIX,
                ASK_MAX_REQUESTS,
                ASK_WINDOW,
                Clock.systemUTC()
        );
    }
}
