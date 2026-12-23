package com.krikbuzz.websocket;

import com.krikbuzz.repository.MatchRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

/**
 * Validates raw WebSocket handshake query parameters: /ws?matchId=<id>&since=<seq>.
 * Rejects missing/unknown matchId and negative/invalid since values before upgrading.
 */
@Component
public class MatchHandshakeInterceptor implements HandshakeInterceptor {

    public static final String ATTR_MATCH_ID = "matchId";
    public static final String ATTR_SINCE = "since";

    private final MatchRepository matchRepository;

    public MatchHandshakeInterceptor(MatchRepository matchRepository) {
        this.matchRepository = matchRepository;
    }

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes
    ) {
        var params = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams();
        String matchId = params.getFirst("matchId");
        if (matchId == null || matchId.isBlank()) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
            return false;
        }
        String trimmedMatchId = matchId.trim();
        if (!matchRepository.existsById(trimmedMatchId)) {
            response.setStatusCode(HttpStatus.NOT_FOUND);
            return false;
        }

        long since = 0L;
        String sinceRaw = params.getFirst("since");
        if (sinceRaw != null && !sinceRaw.isBlank()) {
            try {
                since = Long.parseLong(sinceRaw.trim());
            } catch (NumberFormatException ex) {
                response.setStatusCode(HttpStatus.BAD_REQUEST);
                return false;
            }
            if (since < 0) {
                response.setStatusCode(HttpStatus.BAD_REQUEST);
                return false;
            }
        }

        attributes.put(ATTR_MATCH_ID, trimmedMatchId);
        attributes.put(ATTR_SINCE, since);
        return true;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception
    ) {
        // No-op
    }
}
