package com.krikbuzz.websocket;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.config.RedisConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes real-time WsEvent payloads to Redis Pub/Sub channel krikbuzz:match:{matchId}.
 *
 * IMPORTANT: Intentionally does NOT also publish to the local SubscriptionRegistry.
 * Every instance (including the publisher) receives the event once via RedisMatchEventSubscriber,
 * preventing duplicate delivery for events without sequence numbers (chat, commentary, leaderboard).
 */
@Component
@ConditionalOnProperty(name = "app.realtime.broker", havingValue = "redis")
public class RedisMatchEventPublisher implements MatchEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(RedisMatchEventPublisher.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisMatchEventPublisher(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publish(WsEvent event) {
        if (event == null || event.matchId() == null || event.matchId().isBlank()) {
            return;
        }
        String channel = RedisConfig.CHANNEL_PREFIX + event.matchId();
        try {
            String payload = objectMapper.writeValueAsString(event);
            redisTemplate.convertAndSend(channel, payload);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize WsEvent type={} matchId={} for Redis publish: {}",
                    event.type(), event.matchId(), ex.getMessage());
        } catch (RuntimeException ex) {
            log.warn("Redis publish failed for channel={} type={}; live broadcast skipped safely: {}",
                    channel, event.type(), ex.getMessage());
        }
    }
}
