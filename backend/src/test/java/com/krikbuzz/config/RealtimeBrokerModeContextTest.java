package com.krikbuzz.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.service.InMemoryRateLimiter;
import com.krikbuzz.service.RateLimiterService;
import com.krikbuzz.service.RedisRateLimiter;
import com.krikbuzz.websocket.LocalMatchEventPublisher;
import com.krikbuzz.websocket.MatchEventPublisher;
import com.krikbuzz.websocket.RedisMatchEventPublisher;
import com.krikbuzz.websocket.RedisMatchEventSubscriber;
import com.krikbuzz.websocket.SubscriptionRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RealtimeBrokerModeContextTest {

    private final ApplicationContextRunner baseRunner = new ApplicationContextRunner()
            .withBean(SubscriptionRegistry.class)
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withUserConfiguration(
                    RateLimiterConfig.class,
                    RedisConfig.class,
                    LocalMatchEventPublisher.class,
                    RedisMatchEventPublisher.class,
                    RedisMatchEventSubscriber.class
            );

    @Test
    void defaultLocalModeUsesInMemoryPublisherAndRateLimitersWithoutRedis() {
        baseRunner.run(context -> {
            assertThat(context).hasSingleBean(MatchEventPublisher.class);
            assertThat(context.getBean(MatchEventPublisher.class)).isInstanceOf(LocalMatchEventPublisher.class);
            assertThat(context).doesNotHaveBean(RedisConfig.class);
            assertThat(context).doesNotHaveBean(RedisMatchEventPublisher.class);
            assertThat(context).doesNotHaveBean(RedisMatchEventSubscriber.class);

            assertThat(context.getBean("chatRateLimiter", RateLimiterService.class))
                    .isInstanceOf(InMemoryRateLimiter.class);
            assertThat(context.getBean("askRateLimiter", RateLimiterService.class))
                    .isInstanceOf(InMemoryRateLimiter.class);
        });
    }

    @Test
    void explicitLocalModeMatchesDefaultBehavior() {
        baseRunner.withPropertyValues("app.realtime.broker=local").run(context -> {
            assertThat(context).hasSingleBean(MatchEventPublisher.class);
            assertThat(context.getBean(MatchEventPublisher.class)).isInstanceOf(LocalMatchEventPublisher.class);
            assertThat(context).doesNotHaveBean(RedisMatchEventPublisher.class);
            assertThat(context.getBean("chatRateLimiter", RateLimiterService.class))
                    .isInstanceOf(InMemoryRateLimiter.class);
            assertThat(context.getBean("askRateLimiter", RateLimiterService.class))
                    .isInstanceOf(InMemoryRateLimiter.class);
        });
    }

    @Test
    void redisModeWiresRedisPubSubAndIsolatedRedisRateLimiters() {
        RedisConnectionFactory connectionFactory = mock(RedisConnectionFactory.class);
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);

        baseRunner
                .withPropertyValues("app.realtime.broker=redis", "app.realtime.redis.auto-startup=false")
                .withBean(RedisConnectionFactory.class, () -> connectionFactory)
                .withBean(StringRedisTemplate.class, () -> redisTemplate)
                .run(context -> {
                    assertThat(context).hasSingleBean(MatchEventPublisher.class);
                    assertThat(context.getBean(MatchEventPublisher.class)).isInstanceOf(RedisMatchEventPublisher.class);
                    assertThat(context).doesNotHaveBean(LocalMatchEventPublisher.class);
                    assertThat(context).hasSingleBean(RedisConfig.class);
                    assertThat(context).hasSingleBean(RedisMatchEventSubscriber.class);

                    RateLimiterService chatLimiter = context.getBean("chatRateLimiter", RateLimiterService.class);
                    RateLimiterService askLimiter = context.getBean("askRateLimiter", RateLimiterService.class);

                    assertThat(chatLimiter).isInstanceOf(RedisRateLimiter.class);
                    assertThat(askLimiter).isInstanceOf(RedisRateLimiter.class);
                    assertThat(chatLimiter).isNotSameAs(askLimiter);

                    RedisRateLimiter chat = (RedisRateLimiter) chatLimiter;
                    RedisRateLimiter ask = (RedisRateLimiter) askLimiter;
                    assertThat(chat.getKeyPrefix()).isEqualTo(RedisRateLimiter.CHAT_KEY_PREFIX);
                    assertThat(chat.getMaxRequests()).isEqualTo(5);
                    assertThat(chat.getWindow()).isEqualTo(Duration.ofSeconds(10));
                    assertThat(ask.getKeyPrefix()).isEqualTo(RedisRateLimiter.ASK_KEY_PREFIX);
                    assertThat(ask.getMaxRequests()).isEqualTo(10);
                    assertThat(ask.getWindow()).isEqualTo(Duration.ofSeconds(60));
                });
    }
}
