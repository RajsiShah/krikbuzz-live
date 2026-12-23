package com.krikbuzz.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Receives match events published to Redis Pub/Sub and forwards them to this instance's
 * local SubscriptionRegistry for delivery to connected WebSocket clients.
 */
@Component
@ConditionalOnProperty(name = "app.realtime.broker", havingValue = "redis")
public class RedisMatchEventSubscriber implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(RedisMatchEventSubscriber.class);

    private final SubscriptionRegistry subscriptionRegistry;
    private final ObjectMapper objectMapper;

    public RedisMatchEventSubscriber(SubscriptionRegistry subscriptionRegistry, ObjectMapper objectMapper) {
        this.subscriptionRegistry = subscriptionRegistry;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        if (message == null || message.getBody() == null || message.getBody().length == 0) {
            return;
        }
        try {
            WsEvent event = objectMapper.readValue(message.getBody(), WsEvent.class);
            if (event == null || event.matchId() == null || event.type() == null) {
                log.warn("Ignoring invalid WsEvent payload received from Redis Pub/Sub.");
                return;
            }
            subscriptionRegistry.publish(event);
        } catch (IOException ex) {
            log.warn("Failed to deserialize WsEvent from Redis Pub/Sub: {}", ex.getMessage());
        } catch (RuntimeException ex) {
            log.warn("Failed to dispatch Redis Pub/Sub event to local subscribers: {}", ex.getMessage());
        }
    }
}
