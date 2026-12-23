package com.krikbuzz.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.List;

/**
 * Raw Spring WebSocket handler for /ws?matchId=<id>&since=<seq>.
 */
@Component
public class MatchWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(MatchWebSocketHandler.class);

    private final SubscriptionRegistry subscriptionRegistry;
    private final BallReplayService ballReplayService;
    private final ObjectMapper objectMapper;

    public MatchWebSocketHandler(
            SubscriptionRegistry subscriptionRegistry,
            BallReplayService ballReplayService,
            ObjectMapper objectMapper
    ) {
        this.subscriptionRegistry = subscriptionRegistry;
        this.ballReplayService = ballReplayService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String matchId = (String) session.getAttributes().get(MatchHandshakeInterceptor.ATTR_MATCH_ID);
        Long sinceObj = (Long) session.getAttributes().get(MatchHandshakeInterceptor.ATTR_SINCE);
        long since = sinceObj != null ? sinceObj : 0L;

        if (matchId == null) {
            closeSafely(session, CloseStatus.BAD_DATA);
            return;
        }

        // 1. Register FIRST in REPLAYING state before reading PostgreSQL.
        SubscriptionRegistry.SessionState state = subscriptionRegistry.register(
                session.getId(),
                matchId,
                since,
                event -> sendEvent(session, event),
                () -> closeSafely(session, new CloseStatus(1013, "Replay buffer overflow; please reconnect."))
        );

        try {
            // 2. Query missed balls after session is already buffering live events.
            List<WsEvent> missed = ballReplayService.getMissedBallEvents(matchId, since);
            // 3. Replay history, drain buffered live events without duplicates, switch to LIVE.
            subscriptionRegistry.completeReplay(state, missed);
        } catch (RuntimeException ex) {
            log.warn("WebSocket replay failed for matchId={} sessionId={}: {}",
                    matchId, session.getId(), ex.getMessage());
            subscriptionRegistry.unregister(matchId, session.getId());
            closeSafely(session, CloseStatus.SERVER_ERROR);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String matchId = (String) session.getAttributes().get(MatchHandshakeInterceptor.ATTR_MATCH_ID);
        subscriptionRegistry.unregister(matchId, session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        String matchId = (String) session.getAttributes().get(MatchHandshakeInterceptor.ATTR_MATCH_ID);
        log.debug("WebSocket transport error for matchId={} sessionId={}: {}",
                matchId, session.getId(), exception.getMessage());
        subscriptionRegistry.unregister(matchId, session.getId());
        closeSafely(session, CloseStatus.SERVER_ERROR);
    }

    private void sendEvent(WebSocketSession session, WsEvent event) {
        if (!session.isOpen()) {
            throw new IllegalStateException("Session is closed");
        }
        try {
            String json = objectMapper.writeValueAsString(event);
            session.sendMessage(new TextMessage(json));
        } catch (IOException ex) {
            throw new RuntimeException("Failed to send WebSocket message", ex);
        }
    }

    private void closeSafely(WebSocketSession session, CloseStatus status) {
        try {
            if (session.isOpen()) {
                session.close(status);
            }
        } catch (IOException ignored) {
            // Client already disconnected.
        }
    }
}
