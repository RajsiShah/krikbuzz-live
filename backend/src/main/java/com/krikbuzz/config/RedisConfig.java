package com.krikbuzz.config;

import com.krikbuzz.websocket.RedisMatchEventSubscriber;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * Configures Redis Pub/Sub listener infrastructure when app.realtime.broker=redis.
 * Inactive in default local mode so the application boots cleanly without Redis.
 */
@Configuration
@ConditionalOnProperty(name = "app.realtime.broker", havingValue = "redis")
public class RedisConfig {

    public static final String CHANNEL_PREFIX = "krikbuzz:match:";
    public static final String CHANNEL_PATTERN = CHANNEL_PREFIX + "*";

    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(
            RedisConnectionFactory connectionFactory,
            RedisMatchEventSubscriber subscriber,
            @Value("${app.realtime.redis.auto-startup:true}") boolean autoStartup
    ) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer() {
            @Override
            public boolean isAutoStartup() {
                return autoStartup;
            }
        };
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(subscriber, new PatternTopic(CHANNEL_PATTERN));
        return container;
    }
}
