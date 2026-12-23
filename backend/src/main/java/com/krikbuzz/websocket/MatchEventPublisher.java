package com.krikbuzz.websocket;

/**
 * Abstraction for publishing real-time match events.
 * Phase 5 uses LocalMatchEventPublisher; Phase 12 can plug in RedisMatchEventPublisher
 * without changing SubscriptionRegistry or WebSocket handlers.
 */
public interface MatchEventPublisher {

    void publish(WsEvent event);
}
