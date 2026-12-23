package com.krikbuzz.websocket;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.realtime.broker", havingValue = "local", matchIfMissing = true)
public class LocalMatchEventPublisher implements MatchEventPublisher {

    private final SubscriptionRegistry subscriptionRegistry;

    public LocalMatchEventPublisher(SubscriptionRegistry subscriptionRegistry) {
        this.subscriptionRegistry = subscriptionRegistry;
    }

    @Override
    public void publish(WsEvent event) {
        subscriptionRegistry.publish(event);
    }
}
